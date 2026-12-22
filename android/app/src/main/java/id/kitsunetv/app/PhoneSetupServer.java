package id.kitsunetv.app;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Collections;

/**
 * "Atur dari HP": server HTTP kecil di jaringan rumah agar API key bisa ditempel dari HP
 * (TV tidak bisa copy-paste). Hanya hidup selama layar QR terbuka:
 * - alamat memuat token acak 128-bit, request tanpa token yang cocok dijawab 404;
 * - sekali pakai: berhenti setelah satu key diterima, atau setelah 5 menit;
 * - body dibatasi 4 KB; backend utama tetap hanya mendengar 127.0.0.1.
 * Catatan: koneksi HTTP biasa di LAN (tidak terenkripsi), cukup untuk jaringan rumah.
 */
final class PhoneSetupServer {

    interface Listener {
        /** Dipanggil di thread server. Kembalikan null bila sukses, atau pesan galat. */
        String onKey(String key);
        void onStopped();
    }

    private static final int MAX_BODY = 4096;
    private static final long LIFETIME_MS = 5 * 60 * 1000L;

    private final String token;
    private final Listener listener;
    private final String what;   // mis. "API key" / "Kode sinkron"
    private final String intro;  // kalimat penjelas di halaman HP
    private ServerSocket server;
    private String url;
    private volatile boolean stopped;

    PhoneSetupServer(Listener listener) {
        this("API key", "Tempel API key AI (Gemini, Groq, OpenRouter, dll.) lalu kirim.", listener);
    }

    PhoneSetupServer(String what, String intro, Listener listener) {
        this.what = what;
        this.intro = intro;
        byte[] b = new byte[16];
        new SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format("%02x", x));
        this.token = sb.toString();
        this.listener = listener;
    }

    /** @return URL untuk QR, atau null bila TV tidak punya alamat IPv4 di jaringan lokal. */
    String start() throws Exception {
        InetAddress ip = lanAddress();
        if (ip == null) return null;
        server = new ServerSocket();
        server.bind(new InetSocketAddress(ip, 0));
        server.setSoTimeout(1000);
        url = "http://" + ip.getHostAddress() + ":" + server.getLocalPort() + "/k/" + token;
        Thread t = new Thread(this::loop, "phone-setup");
        t.setDaemon(true);
        t.start();
        return url;
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        try { if (server != null) server.close(); } catch (Exception ignored) {}
        listener.onStopped();
    }

    private void loop() {
        long deadline = System.currentTimeMillis() + LIFETIME_MS;
        while (!stopped && System.currentTimeMillis() < deadline) {
            try (Socket s = server.accept()) {
                s.setSoTimeout(5000);
                if (handle(s)) break;
            } catch (SocketTimeoutException ignored) {
            } catch (Exception e) {
                if (stopped) break;
            }
        }
        // stop() bisa terpanggil sebelum start() selesai mengikat soket: pastikan soket tetap ditutup.
        try { server.close(); } catch (Exception ignored) {}
        stop();
    }

    /** @return true bila key sudah diterima (server boleh berhenti). */
    private boolean handle(Socket s) throws Exception {
        InputStream in = s.getInputStream();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String requestLine = r.readLine();
        if (requestLine == null) return false;
        String[] parts = requestLine.split(" ");
        if (parts.length < 2) return false;
        String method = parts[0];
        String path = parts[1];
        int contentLength = 0;
        String line;
        while ((line = r.readLine()) != null && !line.isEmpty()) {
            int c = line.indexOf(':');
            if (c > 0 && line.substring(0, c).trim().equalsIgnoreCase("content-length")) {
                try { contentLength = Integer.parseInt(line.substring(c + 1).trim()); } catch (NumberFormatException ignored) {}
            }
        }

        OutputStream out = s.getOutputStream();
        String expected = "/k/" + token;
        if (!MessageDigest.isEqual(path.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8))) {
            send(out, 404, "Tidak ditemukan");
            return false;
        }
        if ("GET".equals(method)) {
            send(out, 200, page(null, false));
            return false;
        }
        if (!"POST".equals(method) || contentLength <= 0 || contentLength > MAX_BODY) {
            send(out, 400, page("Permintaan tidak valid.", false));
            return false;
        }
        char[] buf = new char[contentLength];
        int n = 0;
        while (n < contentLength) {
            int k = r.read(buf, n, contentLength - n);
            if (k < 0) break;
            n += k;
        }
        String key = "";
        for (String kv : new String(buf, 0, n).split("&")) {
            if (kv.startsWith("key=")) key = URLDecoder.decode(kv.substring(4), "UTF-8").trim();
        }
        if (key.length() < 8 || key.length() > 512 || !key.matches("[\\x21-\\x7E]+")) {
            send(out, 200, page(what + " kosong atau formatnya tidak dikenali. Coba tempel ulang.", false));
            return false;
        }
        String err = listener.onKey(key);
        if (err != null) {
            send(out, 200, page("Gagal menyimpan: " + err, false));
            return false;
        }
        send(out, 200, page(null, true));
        return true;
    }

    private static void send(OutputStream out, int code, String body) throws Exception {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String status = code == 200 ? "OK" : code == 404 ? "Not Found" : "Bad Request";
        ByteArrayOutputStream h = new ByteArrayOutputStream();
        h.write(("HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Referrer-Policy: no-referrer\r\n"
                + "Connection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        h.write(b);
        out.write(h.toByteArray());
        out.flush();
    }

    private String page(String error, boolean done) {
        String body;
        if (done) {
            body = "<h1>Tersimpan</h1><p>" + what + " sudah masuk ke KitsuneTV di TV. Halaman ini boleh ditutup.</p>";
        } else {
            body = "<h1>" + what + " untuk TV</h1>"
                    + "<p>" + intro + "</p>"
                    + (error != null ? "<p class=e>" + error + "</p>" : "")
                    + "<form method=post><input name=key autocomplete=off autocapitalize=off spellcheck=false "
                    + "placeholder='Tempel di sini' required><button>Kirim ke TV</button></form>";
        }
        return "<!doctype html><html lang=id><head><meta charset=utf-8>"
                + "<meta name=viewport content='width=device-width,initial-scale=1'><title>KitsuneTV</title>"
                + "<style>body{margin:0;padding:24px;background:#101012;color:#f2f0ec;font:16px/1.5 system-ui,sans-serif}"
                + "h1{font-size:20px;font-weight:500;margin:0 0 8px}p{color:#a3a09a;margin:0 0 16px}.e{color:#e0645c}"
                + "input{box-sizing:border-box;width:100%;padding:12px;border-radius:10px;border:1px solid #2a2a2f;"
                + "background:#17171a;color:#f2f0ec;font:inherit;margin-bottom:12px}"
                + "button{width:100%;padding:12px;border:0;border-radius:10px;background:#e8a25c;color:#1a1206;font:inherit;font-weight:500}"
                + "</style></head><body>" + body + "</body></html>";
    }

    /** IPv4 lokal pertama (Wi-Fi atau Ethernet), selain loopback. */
    private static InetAddress lanAddress() throws Exception {
        for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
            for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a;
            }
        }
        return null;
    }
}
