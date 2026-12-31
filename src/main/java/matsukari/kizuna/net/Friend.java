package matsukari.kizuna.net;

import java.util.ArrayList;
import java.util.List;

/** One entry of the friend list. Fields that are not transient are saved. */
public final class Friend {
    public enum Relation { FRIEND, OUTGOING, INCOMING, BLOCKED }

    public static final class Message {
        public boolean mine;
        public long time;
        public String text;

        public Message(boolean mine, long time, String text) {
            this.mine = mine;
            this.time = time;
            this.text = text;
        }
    }

    public String id;
    /** Public key in Base64; null until it has been found. */
    public String key;
    public String name = "";
    public String uuid = "";
    public Relation relation = Relation.OUTGOING;
    public long lastTime;
    public int unread;
    public List<Message> chat = new ArrayList<>();

    public transient boolean online;
    public transient long heard;
    /** menu, single, multi or host. */
    public transient String status = "menu";
    public transient String detail = "";
    /** Can we enter the world this friend is hosting right now? */
    public transient boolean joinable;
    /** The friend sent us an invite: to their world, or to a server when {@link #inviteServer} is set. */
    public transient boolean invitedMe;
    public transient String inviteServer;
    /** We invited this friend to the world we are hosting. */
    public transient boolean invited;

    public String displayName() {
        return name == null || name.isEmpty() ? Crypto.pretty(id) : name;
    }
}
