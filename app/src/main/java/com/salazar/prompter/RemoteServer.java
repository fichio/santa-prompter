package com.salazar.prompter;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pequeno servidor HTTP que roda no celular do teleprompter.
 * Outro celular (ou computador) na mesma rede Wi-Fi abre a página de controle no navegador.
 */
final class RemoteServer {

    interface Api {
        String statusJson();

        String command(String action, String value);

        String addScript(String title, String text);
    }

    private final Api api;
    private final String pin;
    private final byte[] page;
    private ServerSocket server;
    private ExecutorService pool;
    private volatile boolean running;
    private int port = -1;

    RemoteServer(Api api, String pin, String pageHtml) {
        this.api = api;
        this.pin = pin;
        this.page = pageHtml.getBytes(StandardCharsets.UTF_8);
    }

    int getPort() {
        return port;
    }

    /** Inicia o servidor; devolve a porta usada ou -1. */
    int start() {
        if (running) return port;
        for (int p = 8080; p <= 8090; p++) {
            try {
                ServerSocket s = new ServerSocket();
                s.setReuseAddress(true);
                s.bind(new InetSocketAddress(p));
                server = s;
                port = p;
                break;
            } catch (IOException ignored) {
            }
        }
        if (server == null) return -1;
        running = true;
        pool = Executors.newFixedThreadPool(4);
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "remote-server");
        t.setDaemon(true);
        t.start();
        return port;
    }

    void stop() {
        running = false;
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        server = null;
        if (pool != null) pool.shutdownNow();
    }

    private void loop() {
        while (running) {
            try {
                final Socket s = server.accept();
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        handle(s);
                    }
                });
            } catch (Exception e) {
                if (!running) break;
            }
        }
    }

    private void handle(Socket sock) {
        try {
            sock.setSoTimeout(8000);
            InputStream in = new BufferedInputStream(sock.getInputStream());
            String requestLine = readLine(in);
            if (requestLine == null) return;
            int contentLength = 0;
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int c = line.indexOf(':');
                if (c > 0 && line.substring(0, c).trim().equalsIgnoreCase("content-length")) {
                    try {
                        contentLength = Integer.parseInt(line.substring(c + 1).trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            String[] parts = requestLine.split(" ");
            if (parts.length < 2) return;
            String method = parts[0];
            String target = parts[1];
            byte[] body = new byte[Math.max(0, Math.min(contentLength, 2_000_000))];
            int read = 0;
            while (read < body.length) {
                int n = in.read(body, read, body.length - read);
                if (n < 0) break;
                read += n;
            }
            String path = target;
            String query = "";
            int q = target.indexOf('?');
            if (q >= 0) {
                path = target.substring(0, q);
                query = target.substring(q + 1);
            }
            OutputStream out = sock.getOutputStream();
            String prefix = "/" + pin;
            if (!(path.equals(prefix) || path.startsWith(prefix + "/"))) {
                send(out, 404, "text/plain; charset=utf-8",
                        "Endereço incompleto. Use o endereço exato mostrado no teleprompter (com o código de 4 dígitos).".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String sub = path.substring(prefix.length());
            Map<String, String> params = parseQuery(query);
            if (sub.isEmpty() || sub.equals("/")) {
                send(out, 200, "text/html; charset=utf-8", page);
            } else if (sub.equals("/status")) {
                sendJson(out, api.statusJson());
            } else if (sub.equals("/cmd")) {
                sendJson(out, api.command(params.get("a"), params.get("v")));
            } else if (sub.equals("/add") && method.equals("POST")) {
                Map<String, String> form = parseQuery(new String(body, 0, read, StandardCharsets.UTF_8));
                sendJson(out, api.addScript(form.get("title"), form.get("text")));
            } else {
                send(out, 404, "text/plain; charset=utf-8", "404".getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        } finally {
            try {
                sock.close();
            } catch (IOException ignored) {
            }
        }
    }

    private static void sendJson(OutputStream out, String json) throws IOException {
        send(out, 200, "application/json; charset=utf-8", (json == null ? "{}" : json).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(OutputStream out, int code, String type, byte[] body) throws IOException {
        String status = code == 200 ? "OK" : "Not Found";
        String head = "HTTP/1.1 " + code + " " + status + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') break;
            if (c != '\r') b.write(c);
            if (b.size() > 16384) break;
        }
        if (c < 0 && b.size() == 0) return null;
        return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
    }

    static Map<String, String> parseQuery(String q) {
        Map<String, String> m = new HashMap<>();
        if (q == null || q.isEmpty()) return m;
        for (String pair : q.split("&")) {
            int e = pair.indexOf('=');
            try {
                String k = URLDecoder.decode(e >= 0 ? pair.substring(0, e) : pair, "UTF-8");
                String v = e >= 0 ? URLDecoder.decode(pair.substring(e + 1), "UTF-8") : "";
                m.put(k, v);
            } catch (Exception ignored) {
            }
        }
        return m;
    }

    /** IP do aparelho na rede local (Wi-Fi ou roteador do próprio celular). */
    static String localIp() {
        String fallback = null;
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                String name = ni.getName() == null ? "" : ni.getName();
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || a.isLoopbackAddress()) continue;
                    String ip = a.getHostAddress();
                    if (name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("swlan")) return ip;
                    if (a.isSiteLocalAddress() && fallback == null) fallback = ip;
                }
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }
}
