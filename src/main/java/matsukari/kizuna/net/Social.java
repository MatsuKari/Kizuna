package matsukari.kizuna.net;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import javax.crypto.Cipher;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import matsukari.kizuna.net.Friend.Relation;

/**
 * Friends, presence, chat and invitations. There is no Kizuna server: messages go through public MQTT brokers,
 * encrypted for the one friend that can read them, and worlds are joined over a direct ICE connection.
 */
public final class Social implements Mqtt.Listener {
    /** What the network needs to know about the game, and the news it tells it. Called from any thread. */
    public interface Game {
        String playerName();

        String playerUuid();

        /** {status, detail}. */
        String[] activity();

        /** Port of the world being shared, or 0. */
        int hostPort();

        /** May any friend join, or only the ones that were invited? */
        boolean openToFriends();

        Settings settings();

        void event(Event event, Friend friend, String text);
    }

    public enum Event { REQUEST, ACCEPTED, ONLINE, MESSAGE, INVITE, JOINED, LEFT, EMOTE }

    public static final class Settings {
        public List<String> brokers = new ArrayList<>();
        public List<String> stun = new ArrayList<>();
        public String turn = "", turnUser = "", turnPassword = "";
        public boolean invisible;
    }

    public static final class JoinException extends Exception {
        /** Suffix of the translation key. */
        public final String reason;

        JoinException(String reason) {
            super(reason);
            this.reason = reason;
        }
    }

    private static final class Identity {
        String publicKey, privateKey;
        long lastTime;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String PREFIX = "kizuna1/";
    private static final long HEARTBEAT = 45_000, OFFLINE = 110_000;
    public static final int MAX_CHAT = 200, MAX_TEXT = 400, MAX_FRIENDS = 200;

    private final File dir;
    private final Game game;
    private final String id;
    private final byte[] publicKey;
    private final PrivateKey privateKey;
    private final Identity identity;
    private final Map<String, Friend> friends = new LinkedHashMap<>();
    private final Map<String, byte[]> secrets = new ConcurrentHashMap<>();
    private final Map<String, Boolean> seen = Collections.synchronizedMap(new LinkedHashMap<String, Boolean>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> e) { return size() > 2000; }
    });
    private final Map<String, Consumer<JsonObject>> answers = new ConcurrentHashMap<>();
    /** Friends connected to our world, by code. */
    private final Map<String, Tunnel> guests = new ConcurrentHashMap<>();
    private volatile List<Mqtt> brokers = Collections.emptyList();
    private volatile Tunnel joined;
    private volatile Friend host;
    private volatile boolean closed, dirty;
    private long nextHeartbeat;

    public Social(File dir, Game game) throws IOException, GeneralSecurityException {
        this.dir = dir;
        this.game = game;
        Files.createDirectories(dir.toPath());
        File file = new File(dir, "identity.json");
        Identity i = null;
        if (file.exists()) i = GSON.fromJson(read(file), Identity.class);
        if (i == null || i.privateKey == null) {
            KeyPair pair = Crypto.newKeyPair();
            i = new Identity();
            i.publicKey = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
            i.privateKey = Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded());
            write(file, GSON.toJson(i));
            // best effort: only the owner should be able to read the private key
            file.setReadable(false, false);
            file.setReadable(true, true);
        }
        identity = i;
        publicKey = Base64.getDecoder().decode(i.publicKey);
        privateKey = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(i.privateKey)));
        id = Crypto.id(publicKey);
        load();
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** Through a temporary file, so a crash can not leave half a friend list behind. */
    private static void write(File f, String text) throws IOException {
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
    }

    private void load() {
        File f = new File(dir, "friends.json");
        if (!f.exists()) return;
        try {
            for (Friend x : GSON.fromJson(read(f), Friend[].class)) {
                if (x == null || x.id == null || x.relation == null) continue;
                if (x.chat == null) x.chat = new ArrayList<>();
                x.status = "menu";
                x.detail = "";
                friends.put(x.id, x);
            }
        } catch (IOException | RuntimeException e) {
            Threads.LOG.error("The friend list could not be read, keeping a copy", e);
            f.renameTo(new File(dir, "friends-broken-" + System.currentTimeMillis() + ".json"));
        }
    }

    private synchronized void save() {
        dirty = false;
        try {
            write(new File(dir, "friends.json"), GSON.toJson(friends.values()));
            write(new File(dir, "identity.json"), GSON.toJson(identity));
        } catch (IOException e) {
            Threads.LOG.error("The friend list could not be saved", e);
        }
    }

    public void start() {
        reconnect();
        Threads.daemon("Kizuna social", () -> {
            while (!closed) {
                try {
                    tick();
                } catch (RuntimeException e) {
                    Threads.LOG.error("Social tick failed", e);
                }
                Threads.sleep(500);
            }
        }).start();
    }

    /** Applies a new list of brokers. */
    public synchronized void reconnect() {
        for (Mqtt m : brokers) m.close();
        List<Mqtt> list = new ArrayList<>();
        for (String b : game.settings().brokers) {
            if (b.trim().isEmpty()) continue;
            Mqtt m = new Mqtt(b, this);
            m.subscribe(PREFIX + "m/" + id);
            for (Friend f : friends.values()) if (f.key == null) m.subscribe(PREFIX + "k/" + f.id);
            list.add(m);
        }
        brokers = list;
        for (Mqtt m : list) m.start();
    }

    /** Says goodbye and leaves. */
    public void close() {
        if (closed) return;
        for (Friend f : list()) if (f.relation == Relation.FRIEND && f.online) send(f, message("bye"));
        closed = true;
        save();
        for (Mqtt m : brokers) m.close();
        Tunnel t = joined;
        if (t != null) t.close();
        for (Tunnel g : new ArrayList<>(guests.values())) g.close();
    }

    public String code() { return Crypto.pretty(id); }

    public boolean isOnline() {
        for (Mqtt m : brokers) if (m.isConnected()) return true;
        return false;
    }

    public List<Mqtt> brokers() { return brokers; }

    /** Friends first the ones online, then by name. */
    public List<Friend> list() {
        List<Friend> out;
        synchronized (this) {
            out = new ArrayList<>(friends.values());
        }
        out.sort((a, b) -> a.relation != b.relation ? a.relation.compareTo(b.relation)
            : a.online != b.online ? (a.online ? -1 : 1) : a.displayName().compareToIgnoreCase(b.displayName()));
        return out;
    }

    public synchronized Friend get(String friendId) { return friends.get(friendId); }

    public Map<String, Tunnel> guests() { return guests; }

    public Tunnel joined() { return joined; }

    /** We are in the world of this friend, or on the way there. */
    public boolean isWith(Friend f) {
        Tunnel t = joined;
        return f == host && t != null && t.isOpen();
    }

    // ---- friend list ----

    /** @return null when the request is on its way, or the suffix of an error message */
    public String add(String typed) {
        String code = Crypto.parseId(typed);
        if (code == null) return "bad_code";
        if (code.equals(id)) return "own_code";
        Friend f;
        synchronized (this) {
            f = friends.get(code);
            if (f != null && f.relation == Relation.FRIEND) return "already";
            if (f != null && f.relation == Relation.INCOMING) {
                accept(f);
                return null;
            }
            if (f == null) {
                if (friends.size() >= MAX_FRIENDS) return "full";
                f = new Friend();
                f.id = code;
                friends.put(code, f);
            }
            f.relation = Relation.OUTGOING;
            dirty = true;
        }
        if (f.key == null) for (Mqtt m : brokers) m.subscribe(PREFIX + "k/" + code);
        else send(f, message("request"));
        return null;
    }

    public void accept(Friend f) {
        f.relation = Relation.FRIEND;
        dirty = true;
        send(f, message("accept"));
        presence(f, true);
    }

    /** Ends a friendship, cancels a request or turns one down. */
    public void remove(Friend f, boolean block) {
        if (f.key != null) send(f, message("remove"));
        synchronized (this) {
            if (block && f.key != null) {
                f.relation = Relation.BLOCKED;
                f.chat.clear();
                f.online = false;
            } else {
                friends.remove(f.id);
            }
            dirty = true;
        }
        for (Mqtt m : brokers) m.unsubscribe(PREFIX + "k/" + f.id);
        Tunnel t = guests.remove(f.id);
        if (t != null) t.close();
    }

    public void chat(Friend f, String text) {
        text = clean(text, MAX_TEXT);
        if (text.isEmpty() || f.relation != Relation.FRIEND) return;
        JsonObject m = message("chat");
        m.addProperty("x", text);
        send(f, m);
        remember(f, true, text);
    }

    private void remember(Friend f, boolean mine, String text) {
        synchronized (this) {
            // the list is replaced, never changed, so the screen can read it at any time
            List<Friend.Message> chat = new ArrayList<>(f.chat);
            chat.add(new Friend.Message(mine, System.currentTimeMillis(), text));
            f.chat = chat.size() > MAX_CHAT ? new ArrayList<>(chat.subList(chat.size() - MAX_CHAT, chat.size())) : chat;
            dirty = true;
        }
    }

    public void markRead(Friend f) {
        if (f.unread != 0) {
            f.unread = 0;
            dirty = true;
        }
    }

    /** Invites to the world being hosted, or to {@code server} when it is given. */
    public void invite(Friend f, String server) {
        JsonObject m = message("invite");
        if (server != null) m.addProperty("a", server);
        else f.invited = true;
        send(f, m);
        presence(f, false);
    }

    /** Tells friends on a server without the mod which emote is playing. */
    public void emote(String emote) {
        for (Friend f : list()) {
            if (f.relation != Relation.FRIEND || !f.online || !"multi".equals(f.status)) continue;
            JsonObject m = message("emote");
            m.addProperty("x", emote);
            send(f, m);
        }
    }

    /** The activity changed: tell everyone now instead of at the next heartbeat. */
    public synchronized void refresh() {
        nextHeartbeat = Math.min(nextHeartbeat, System.currentTimeMillis() + 400);
    }

    public void stopHosting() {
        for (Tunnel t : new ArrayList<>(guests.values())) t.close();
        for (Friend f : list()) f.invited = false;
        refresh();
    }

    // ---- messages ----

    private JsonObject message(String kind) {
        JsonObject o = new JsonObject();
        o.addProperty("k", kind);
        o.addProperty("i", Base64.getEncoder().encodeToString(Crypto.random(9)));
        synchronized (this) {
            // never goes back, even if the clock of the computer does
            identity.lastTime = Math.max(System.currentTimeMillis(), identity.lastTime + 1);
            o.addProperty("t", identity.lastTime);
        }
        o.addProperty("n", game.playerName());
        o.addProperty("u", game.playerUuid());
        return o;
    }

    private byte[] secret(String friendId, String key) throws GeneralSecurityException {
        byte[] s = secrets.get(friendId);
        if (s == null) {
            byte[] shared = Crypto.agree(privateKey, Crypto.publicKey(Base64.getDecoder().decode(key)));
            secrets.put(friendId, s = Crypto.derive(shared, new byte[0], "kizuna mailbox", 16));
        }
        return s;
    }

    /** Envelope: version, public key of the sender (length first), nonce, AES-GCM of the JSON with the target as extra data. */
    private void send(Friend f, JsonObject m) {
        if (f.key == null) return;
        try {
            byte[] nonce = Crypto.random(12), text = m.toString().getBytes(StandardCharsets.UTF_8);
            byte[] body = Crypto.gcm(Cipher.ENCRYPT_MODE, secret(f.id, f.key), nonce, (id + f.id).getBytes(StandardCharsets.UTF_8), text, 0, text.length);
            byte[] all = Crypto.concat(new byte[] {1, (byte) publicKey.length}, publicKey, nonce, body);
            for (Mqtt b : brokers) b.publish(PREFIX + "m/" + f.id, all, false);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            Threads.LOG.error("Could not write to {}", f.displayName(), e);
        }
    }

    @Override
    public void onConnected(Mqtt client) {
        client.publish(PREFIX + "k/" + id, publicKey, true);
        for (Friend f : list()) {
            if (f.relation == Relation.OUTGOING) send(f, message("request"));
            else if (f.relation == Relation.FRIEND) presence(f, true);
        }
    }

    @Override
    public void onMessage(Mqtt client, String topic, byte[] payload) {
        if (topic.startsWith(PREFIX + "k/")) {
            String code = topic.substring(PREFIX.length() + 2);
            Friend f = get(code);
            // anyone can write to a public topic: the code itself proves that the key is right
            if (f == null || f.key != null || payload.length > 120 || !Crypto.id(payload).equals(code)) return;
            f.key = Base64.getEncoder().encodeToString(payload);
            dirty = true;
            for (Mqtt m : brokers) m.unsubscribe(topic);
            if (f.relation == Relation.OUTGOING) send(f, message("request"));
            return;
        }
        if (!topic.equals(PREFIX + "m/" + id) || payload.length < 2 || payload[0] != 1) return;
        int n = payload[1] & 0xFF;
        if (payload.length < 2 + n + 12 + 16) return;
        byte[] key = Arrays.copyOfRange(payload, 2, 2 + n), nonce = Arrays.copyOfRange(payload, 2 + n, 14 + n);
        String from = Crypto.id(key), key64 = Base64.getEncoder().encodeToString(key);
        Friend f = get(from);
        if (f != null && f.relation == Relation.BLOCKED || from.equals(id)) return;
        JsonObject m;
        try {
            byte[] s = f != null ? secret(from, key64)
                : Crypto.derive(Crypto.agree(privateKey, Crypto.publicKey(key)), new byte[0], "kizuna mailbox", 16);
            byte[] text = Crypto.gcm(Cipher.DECRYPT_MODE, s, nonce, (from + id).getBytes(StandardCharsets.UTF_8), payload, 14 + n, payload.length - 14 - n);
            m = new JsonParser().parse(new String(text, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (GeneralSecurityException | RuntimeException e) {
            return;
        }
        String kind = string(m, "k", 16);
        long time = m.get("t").getAsLong();
        // every broker delivers its own copy
        if (seen.put(from + string(m, "i", 16), true) != null) return;
        if (f == null) {
            if (kind.equals("request")) incoming(from, key64, m, time);
            return;
        }
        if (time < f.lastTime - 60_000) return; // recorded and played again
        synchronized (this) {
            f.lastTime = Math.max(f.lastTime, time);
            if (f.key == null) f.key = key64;
        }
        String name = clean(string(m, "n", 16), 16), uuid = string(m, "u", 36);
        if (!name.isEmpty() && !name.equals(f.name) || !uuid.equals(f.uuid)) {
            f.name = name;
            f.uuid = uuid;
            dirty = true;
        }
        handle(f, kind, m);
    }

    private void incoming(String from, String key, JsonObject m, long time) {
        Friend f = new Friend();
        synchronized (this) {
            int waiting = 0;
            for (Friend x : friends.values()) if (x.relation == Relation.INCOMING) waiting++;
            if (waiting >= 30 || friends.size() >= MAX_FRIENDS) return;
            f.id = from;
            f.key = key;
            f.lastTime = time;
            f.name = clean(string(m, "n", 16), 16);
            f.uuid = string(m, "u", 36);
            f.relation = Relation.INCOMING;
            friends.put(from, f);
            dirty = true;
        }
        game.event(Event.REQUEST, f, "");
    }

    private void handle(Friend f, String kind, JsonObject m) {
        switch (kind) {
            case "request":
                if (f.relation == Relation.FRIEND) {
                    send(f, message("accept"));
                } else if (f.relation == Relation.OUTGOING) { // both asked
                    accept(f);
                    game.event(Event.ACCEPTED, f, "");
                }
                return;
            case "accept":
                if (f.relation == Relation.OUTGOING) {
                    f.relation = Relation.FRIEND;
                    dirty = true;
                    game.event(Event.ACCEPTED, f, "");
                    presence(f, true);
                }
                return;
            case "remove":
                synchronized (this) {
                    friends.remove(f.id);
                    dirty = true;
                }
                Tunnel t = guests.remove(f.id);
                if (t != null) t.close();
                return;
            default:
        }
        if (f.relation != Relation.FRIEND) return;
        f.heard = System.currentTimeMillis();
        switch (kind) {
            case "presence": {
                boolean was = f.online;
                f.online = true;
                f.status = string(m, "s", 8);
                f.detail = clean(string(m, "d", 48), 48);
                f.joinable = m.has("j");
                if (!f.joinable && f.inviteServer == null) f.invitedMe = false;
                if (m.has("h") || !was) presence(f, false);
                if (!was) game.event(Event.ONLINE, f, "");
                break;
            }
            case "bye":
                offline(f);
                break;
            case "chat": {
                String text = clean(string(m, "x", MAX_TEXT), MAX_TEXT);
                if (text.isEmpty()) break;
                f.unread++;
                remember(f, false, text);
                game.event(Event.MESSAGE, f, text);
                break;
            }
            case "invite":
                f.invitedMe = true;
                f.inviteServer = m.has("a") ? clean(string(m, "a", 80), 80) : null;
                game.event(Event.INVITE, f, f.inviteServer);
                break;
            case "emote":
                game.event(Event.EMOTE, f, string(m, "x", 32));
                break;
            case "offer":
                Threads.daemon("Kizuna guest " + f.displayName(), () -> hostSide(f, m)).start();
                break;
            case "answer":
            case "refuse":
                Consumer<JsonObject> c = answers.remove(f.id + string(m, "s", 32));
                if (c != null) c.accept(m);
                break;
            default:
        }
    }

    private void offline(Friend f) {
        f.online = f.joinable = f.invitedMe = false;
        f.inviteServer = null;
    }

    private static String string(JsonObject o, String field, int max) {
        JsonElement e = o.get(field);
        String s = e == null || !e.isJsonPrimitive() ? "" : e.getAsString();
        return s.length() > max ? s.substring(0, max) : s;
    }

    /** One line, without color codes or control characters. */
    static String clean(String s, int max) {
        s = s.replaceAll("[\\p{Cntrl}\u00a7]", " ").trim();
        return s.length() > max ? s.substring(0, max) : s;
    }

    private void presence(Friend f, boolean wantAnswer) {
        if (game.settings().invisible) return;
        String[] a = game.activity();
        JsonObject m = message("presence");
        m.addProperty("s", a[0]);
        m.addProperty("d", a[1]);
        if (mayJoin(f)) m.addProperty("j", 1);
        if (wantAnswer) m.addProperty("h", 1);
        send(f, m);
    }

    private boolean mayJoin(Friend f) {
        return game.hostPort() != 0 && (game.openToFriends() || f.invited);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        boolean beat;
        synchronized (this) {
            beat = now >= nextHeartbeat || nextHeartbeat > now + HEARTBEAT * 2;
            if (beat) nextHeartbeat = now + HEARTBEAT;
        }
        for (Friend f : list()) {
            if (f.online && Math.abs(now - f.heard) > OFFLINE) offline(f);
            if (!beat) continue;
            if (f.relation == Relation.FRIEND) presence(f, false);
            else if (f.relation == Relation.OUTGOING) send(f, message("request"));
        }
        if (dirty) save();
        Tunnel t = joined;
        if (t != null && t.idle() > 60_000) t.close();
        for (Tunnel g : guests.values()) if (g.idle() > 60_000) g.close();
    }

    // ---- direct connections ----

    private IceAgent agent(boolean controlling) throws IOException {
        Settings s = game.settings();
        return new IceAgent(controlling, s.turn, s.turnUser, s.turnPassword);
    }

    private JsonObject describe(String kind, String session, IceAgent agent, List<String> candidates, KeyPair pair) {
        JsonObject m = message(kind);
        m.addProperty("s", session);
        m.addProperty("f", agent.ufrag);
        m.addProperty("p", agent.password);
        JsonArray a = new JsonArray();
        for (String c : candidates) a.add(new com.google.gson.JsonPrimitive(c));
        m.add("c", a);
        m.addProperty("e", Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
        return m;
    }

    private static List<String> candidates(JsonObject m) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : m.getAsJsonArray("c")) if (out.size() < 32) out.add(e.getAsString());
        return out;
    }

    /** Fresh keys for one connection, tied to both identities. First the guest's, then the host's. */
    private byte[][] keys(Friend f, KeyPair mine, JsonObject theirs, String session) throws GeneralSecurityException {
        byte[] fresh = Crypto.agree(mine.getPrivate(), Crypto.publicKey(Base64.getDecoder().decode(string(theirs, "e", 200))));
        return ReliableLink.splitKeys(Crypto.derive(Crypto.concat(fresh, secret(f.id, f.key)), session.getBytes(StandardCharsets.UTF_8), "kizuna tunnel", 32));
    }

    private static boolean await(IceAgent agent) {
        while (agent.state() == IceAgent.State.CHECKING) Threads.sleep(10);
        return agent.state() == IceAgent.State.CONNECTED;
    }

    private void hostSide(Friend f, JsonObject offer) {
        String session = string(offer, "s", 32);
        int port = game.hostPort();
        if (!mayJoin(f)) {
            JsonObject no = message("refuse");
            no.addProperty("s", session);
            no.addProperty("r", port == 0 ? "not_hosting" : "not_invited");
            send(f, no);
            return;
        }
        IceAgent agent = null;
        try {
            KeyPair pair = Crypto.newKeyPair();
            agent = agent(false);
            List<String> mine = agent.gather(game.settings().stun, 2500);
            agent.connect(string(offer, "f", 64), string(offer, "p", 64), candidates(offer));
            send(f, describe("answer", session, agent, mine, pair));
            byte[][] keys = keys(f, pair, offer, session);
            if (!await(agent)) {
                Threads.LOG.warn("{} could not connect to this world: {}", f.displayName(), agent.describe());
                agent.close();
                return;
            }
            Tunnel[] self = new Tunnel[1];
            Tunnel t = new Tunnel(agent, keys[1], keys[0], port, () -> {
                if (guests.remove(f.id, self[0])) game.event(Event.LEFT, f, "");
            });
            self[0] = t;
            Tunnel old = guests.put(f.id, t);
            if (old != null) old.close();
            else game.event(Event.JOINED, f, "");
        } catch (IOException | GeneralSecurityException | RuntimeException e) {
            Threads.LOG.warn("Connection with {} failed", f.displayName(), e);
            if (agent != null) agent.close();
        }
    }

    /**
     * Connects to the world of a friend; blocks for up to half a minute.
     *
     * @param progress receives the suffixes of the messages to show
     * @return the local port the game has to connect to
     */
    public int join(Friend f, Consumer<String> progress) throws JoinException {
        if (!isOnline()) throw new JoinException("no_network");
        Tunnel previous = joined;
        if (previous != null) previous.close();
        String session = Base64.getEncoder().encodeToString(Crypto.random(15));
        IceAgent agent = null;
        try {
            progress.accept("gathering");
            KeyPair pair = Crypto.newKeyPair();
            agent = agent(true);
            List<String> mine = agent.gather(game.settings().stun, 2500);
            JsonObject[] answer = new JsonObject[1];
            answers.put(f.id + session, m -> {
                synchronized (answer) {
                    answer[0] = m;
                    answer.notifyAll();
                }
            });
            progress.accept("calling");
            send(f, describe("offer", session, agent, mine, pair));
            synchronized (answer) {
                long end = System.currentTimeMillis() + 12_000;
                while (answer[0] == null && System.currentTimeMillis() < end) answer.wait(200);
            }
            answers.remove(f.id + session);
            if (answer[0] == null) throw new JoinException("no_answer");
            if (string(answer[0], "k", 16).equals("refuse")) {
                String r = string(answer[0], "r", 32);
                throw new JoinException(r.equals("not_invited") ? r : "not_hosting");
            }
            progress.accept("connecting");
            byte[][] keys = keys(f, pair, answer[0], session);
            agent.connect(string(answer[0], "f", 64), string(answer[0], "p", 64), candidates(answer[0]));
            if (!await(agent)) {
                Threads.LOG.warn("Could not connect to {}: {}", f.displayName(), agent.describe());
                throw new JoinException(!agent.stunWorked() ? "udp_blocked" : agent.behindSymmetricNat() ? "strict_nat" : "ice_failed");
            }
            Tunnel t = new Tunnel(agent, keys[0], keys[1], 0, () -> {});
            host = f;
            joined = t;
            f.invitedMe = false;
            return t.port();
        } catch (JoinException e) {
            if (agent != null) agent.close();
            throw e;
        } catch (IOException | GeneralSecurityException | InterruptedException | RuntimeException e) {
            Threads.LOG.error("Joining {} failed", f.displayName(), e);
            if (agent != null) agent.close();
            throw new JoinException("ice_failed");
        }
    }
}
