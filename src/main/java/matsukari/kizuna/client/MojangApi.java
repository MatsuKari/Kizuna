package matsukari.kizuna.client;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.net.ssl.HttpsURLConnection;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import matsukari.kizuna.net.Tls;
import net.minecraft.client.Minecraft;

/** The part of the official account service that changes skins and capes. Only talks to hosts of Mojang. Never on the main thread. */
final class MojangApi {
    static final class Skin {
        byte[] png;
        boolean slim;
        String name;
    }

    static final class Cape {
        String id, name, url;
        boolean active;
    }

    /** What the server answered when it was not good news. */
    static final class HttpException extends IOException {
        final int code;

        HttpException(int code, String body) {
            super("HTTP " + code + ": " + body);
            this.code = code;
        }
    }

    private static final String PROFILE = "https://api.minecraftservices.com/minecraft/profile";
    private static final int MAX = 1 << 20;

    private MojangApi() {}

    private static byte[] request(String method, String url, boolean login, String type, byte[] body) throws IOException {
        URL u = new URL(url);
        if (!u.getHost().endsWith(".mojang.com") && !u.getHost().endsWith(".minecraft.net") && !u.getHost().endsWith(".minecraftservices.com")) {
            throw new IOException("unexpected host " + u.getHost());
        }
        HttpURLConnection c = (HttpURLConnection) u.openConnection(Minecraft.getMinecraft().getProxy());
        if (c instanceof HttpsURLConnection) ((HttpsURLConnection) c).setSSLSocketFactory(Tls.factory());
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10_000);
        c.setReadTimeout(20_000);
        c.setRequestMethod(method);
        if (login) c.setRequestProperty("Authorization", "Bearer " + Minecraft.getMinecraft().getSession().getToken());
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", type);
            try (OutputStream o = c.getOutputStream()) {
                o.write(body);
            }
        }
        int code = c.getResponseCode();
        try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; in != null && (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                if (out.size() > MAX) throw new IOException("answer too long");
            }
            if (code < 200 || code >= 300) {
                String s = out.toString("UTF-8");
                throw new HttpException(code, s.substring(0, Math.min(200, s.length())));
            }
            return out.toByteArray();
        }
    }

    private static JsonObject json(byte[] b) throws IOException {
        try {
            return new JsonParser().parse(new String(b, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (RuntimeException e) {
            throw new IOException("unexpected answer", e);
        }
    }

    static void uploadSkin(byte[] png, boolean slim) throws IOException {
        String line = "kizuna" + Long.toHexString(System.nanoTime());
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        b.write(("--" + line + "\r\nContent-Disposition: form-data; name=\"variant\"\r\n\r\n" + (slim ? "slim" : "classic") + "\r\n--" + line
            + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"skin.png\"\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        b.write(png);
        b.write(("\r\n--" + line + "--\r\n").getBytes(StandardCharsets.UTF_8));
        request("POST", PROFILE + "/skins", true, "multipart/form-data; boundary=" + line, b.toByteArray());
    }

    /** Capes that belong to the account. */
    static List<Cape> capes() throws IOException {
        List<Cape> out = new ArrayList<>();
        JsonObject o = json(request("GET", PROFILE, true, null, null));
        if (o.has("capes")) {
            for (JsonElement e : o.getAsJsonArray("capes")) {
                JsonObject c = e.getAsJsonObject();
                Cape cape = new Cape();
                cape.id = c.get("id").getAsString();
                cape.name = c.has("alias") ? c.get("alias").getAsString() : cape.id;
                cape.url = c.get("url").getAsString();
                cape.active = c.has("state") && c.get("state").getAsString().equals("ACTIVE");
                out.add(cape);
            }
        }
        return out;
    }

    /** @param id null hides the cape */
    static void wearCape(String id) throws IOException {
        if (id == null) {
            request("DELETE", PROFILE + "/capes/active", true, null, null);
        } else {
            JsonObject o = new JsonObject();
            o.addProperty("capeId", id);
            request("PUT", PROFILE + "/capes/active", true, "application/json", o.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    static byte[] texture(String url) throws IOException {
        return request("GET", url.replaceFirst("^http://", "https://"), false, null, null);
    }

    /** Current skin of any player. */
    static Skin skinOf(String player) throws IOException {
        JsonObject id = json(request("GET", "https://api.mojang.com/users/profiles/minecraft/" + player, false, null, null));
        JsonObject profile = json(request("GET", "https://sessionserver.mojang.com/session/minecraft/profile/" + id.get("id").getAsString(), false, null, null));
        for (JsonElement e : profile.getAsJsonArray("properties")) {
            JsonObject p = e.getAsJsonObject();
            if (!p.get("name").getAsString().equals("textures")) continue;
            JsonObject t = json(Base64.getDecoder().decode(p.get("value").getAsString())).getAsJsonObject("textures");
            if (!t.has("SKIN")) break;
            JsonObject skin = t.getAsJsonObject("SKIN");
            Skin s = new Skin();
            s.name = id.get("name").getAsString();
            s.slim = skin.has("metadata") && skin.getAsJsonObject("metadata").has("model");
            s.png = texture(skin.get("url").getAsString());
            return s;
        }
        throw new HttpException(404, "no skin");
    }
}
