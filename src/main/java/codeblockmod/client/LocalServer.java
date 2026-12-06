/*
 * Copyright (C) 2026 zsxydh
 * 
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package codeblockmod.client;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import codeblockmod.client.CodeBlockModClient;

/**
 * 只监听 127.0.0.1 的极简 HTTP 服务，给内嵌浏览器提供 Blockly 页面与程序读写接口。
 * 路由：
 *   GET  /editor.html?id=..&prog=..  编辑器页面
 *   GET  /blockly/blockly.min.js     Blockly 库
 *   GET  /load?id=..                 当前程序源码（纯文本）
 *   POST /save  {"id":..,"ext":..,"code":..}  保存程序（JSON）
 */
public class LocalServer {
    private ServerSocket server;
    private int port;
    private volatile boolean running = true;
    /** 编辑器请求关闭界面（保存并应用后触发），由客户端每帧轮询消费。 */
    private volatile boolean closeRequested = false;
    /** 编辑器「在浏览器打开」按钮回调：收到 /openBrowser 时在系统浏览器打开编辑器。 */
    public static Consumer<String> browserOpener = null;

    /** 编辑器 /save 后通过 /close 置位，CodeBlockModClient 每帧取走并关闭 BlocklyScreen。 */
    boolean takeCloseRequest() {
        boolean b = closeRequested;
        closeRequested = false;
        return b;
    }

    public void start(int requestedPort) throws IOException {
        server = new ServerSocket(requestedPort, 16, InetAddress.getByName("127.0.0.1"));
        port = server.getLocalPort();
        Thread t = new Thread(this::loop, "codeblock-local-server");
        t.setDaemon(true);
        t.start();
    }

    public int getPort() {
        return port;
    }

    public void stop() {
        running = false;
        try {
            server.close();
        } catch (Exception ignored) {
        }
    }

    private void loop() {
        while (running && !server.isClosed()) {
            try (Socket s = server.accept()) {
                s.setSoTimeout(10000);
                handle(s);
            } catch (Exception ignored) {
            }
        }
    }

    private void handle(Socket socket) throws IOException {
        PushbackInputStream in = new PushbackInputStream(socket.getInputStream(), 8192);
        OutputStream out = socket.getOutputStream();

        String requestLine = readLine(in);
        if (requestLine == null || requestLine.isEmpty()) {
            return;
        }
        String[] parts = requestLine.split(" ");
        if (parts.length < 2) {
            return;
        }
        String method = parts[0];
        String rawPath = parts[1];

        int contentLength = 0;
        String header;
        while ((header = readLine(in)) != null && !header.isEmpty()) {
            String lower = header.toLowerCase();
            if (lower.startsWith("content-length:")) {
                try {
                    contentLength = Integer.parseInt(header.substring(header.indexOf(':') + 1).trim());
                } catch (Exception ignored) {
                }
            }
        }

        String body = "";
        if (contentLength > 0) {
            byte[] buf = new byte[contentLength];
            int off = 0;
            while (off < contentLength) {
                int r = in.read(buf, off, contentLength - off);
                if (r < 0) {
                    break;
                }
                off += r;
            }
            body = new String(buf, 0, off, StandardCharsets.UTF_8);
        }

        String[] split = rawPath.split("\\?", 2);
        String path = split[0];
        String query = split.length > 1 ? split[1] : "";

        if (path.equals("/") || path.equals("/editor.html")) {
            byte[] data = readResource("/web/editor.html");
            if (data != null) {
                send(out, 200, "text/html; charset=utf-8", data);
            } else {
                send(out, 404, "text/plain; charset=utf-8", "editor.html missing".getBytes(StandardCharsets.UTF_8));
            }
        } else if (path.contains("blockly")) {
            byte[] data = readResource("/web/blockly/blockly.min.js");
            if (data != null) {
                send(out, 200, "application/javascript; charset=utf-8", data);
            } else {
                send(out, 404, "text/plain; charset=utf-8", "blockly missing".getBytes(StandardCharsets.UTF_8));
            }
        } else if (path.equals("/load")) {
            String id = queryParam(query, "id");
            Optional<String> blocksOpt = CodeBlockModClient.loadBlocks(id);
            Optional<String> progOpt = CodeBlockModClient.loadProgram(id);
            Optional<String> cmdOpt = CodeBlockModClient.loadCmdProg(id);
            String code = progOpt.orElse("");
            String xml = blocksOpt.orElse("");
            String cmd = cmdOpt.orElse("");
            boolean exists = blocksOpt.isPresent() || progOpt.isPresent();
            String json = "{\"exists\":" + exists + ",\"xml\":" + jsonStringLit(xml) + ",\"code\":" + jsonStringLit(code)
                    + ",\"cmd\":" + jsonStringLit(cmd) + "}";
            send(out, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/save") && "POST".equalsIgnoreCase(method)) {
            String id = jsonString(body, "id");
            String ext = jsonString(body, "ext");
            String code = jsonString(body, "code");
            String xml = jsonString(body, "xml");
            if (id == null || id.isEmpty() || code == null) {
                send(out, 400, "text/plain; charset=utf-8", "bad request".getBytes(StandardCharsets.UTF_8));
            } else {
                CodeBlockModClient.saveProgram(id, ext, code, xml);
                String cmd = jsonString(body, "cmd");
                if (cmd != null) {
                    CodeBlockModClient.saveCmdProg(id, cmd);
                }
                String timeline = jsonString(body, "timeline");
                if (timeline != null && !timeline.isEmpty()) {
                    CodeBlockModClient.saveTimeline(id, timeline);
                }
                send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
            }
        } else if (path.equals("/compile") && "POST".equalsIgnoreCase(method)) {
            String id = queryParam(query, "id");
            String json = CodeBlockModClient.compileProgram(id);
            send(out, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/awa/prank")) {
            // 图形化编辑器里点开「[Win] 小窗口配置」时触发；仅 AWA 模式生效
            if (AwaMode.isEnabled()) {
                Minecraft.getInstance().execute(AwaPrank::trigger);
            }
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/close")) {
            closeRequested = true;
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/openBrowser")) {
            // 编辑器内「在浏览器打开」按钮：切到系统默认浏览器（独立窗口，IME/快捷键正常）
            String id = queryParam(query, "id");
            if (browserOpener != null && id != null && !id.isEmpty()) {
                final String fid = id;
                Minecraft.getInstance().execute(() -> browserOpener.accept(fid));
            }
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/openJavaFile")) {
            // 编辑器「用默认应用打开 Java 代码」按钮：在系统默认应用打开该方块对应的 CB_<id>.java
            final String jid = queryParam(query, "id");
            if (jid != null && !jid.isEmpty()) {
                Minecraft.getInstance().execute(() -> CodeBlockModClient.openJavaFile(jid));
            }
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/openFolder")) {
            // 编辑器「打开代码文件夹」按钮：在文件管理器打开程序目录
            Minecraft.getInstance().execute(() -> CodeBlockModClient.openFolder());
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/api/screenInfo")) {
            // 编辑器「检测当前界面」按钮：返回当前 Screen 类名+所属模组（配合「复刻界面」积木查类名）。
            // 检测须在主线程（读 MC 状态），execute+Future 同步等待，2s 超时兜底（主线程卡死时不挂 HTTP 线程）。
            String text;
            try {
                java.util.concurrent.CompletableFuture<String> fut = new java.util.concurrent.CompletableFuture<>();
                Minecraft.getInstance().execute(() -> {
                    try {
                        fut.complete(codeblockmod.client.ScreenInfoDetector.detect());
                    } catch (Throwable t) {
                        fut.complete("检测失败: " + t);
                    }
                });
                text = fut.get(2, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Throwable t) {
                text = "检测失败（主线程繁忙或超时）: " + t;
            }
            send(out, 200, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/api/windowInfo/start")) {
            // 编辑器「检测窗口信息」按钮：进入捕获状态，等用户切到目标窗口后采集
            codeblockmod.client.WindowInfoProbe.start();
            send(out, 200, "application/json; charset=utf-8",
                    codeblockmod.client.WindowInfoProbe.statusJson().getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/api/windowInfo/status")) {
            // 捕获状态轮询：waiting / captured（带信息文本）/ timeout / unsupported / idle
            send(out, 200, "application/json; charset=utf-8",
                    codeblockmod.client.WindowInfoProbe.statusJson().getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/api/windowInfo/cancel")) {
            codeblockmod.client.WindowInfoProbe.cancel();
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/api/icons")) {
            // V3.37：列出存档 res/icons/ 下的图片文件（任务栏分组积木「点击选择图标」用）。
            // 只列 ImageIO 支持的格式；目录不存在返回空数组。
            StringBuilder json = new StringBuilder("[");
            try {
                java.nio.file.Path dir = codeblockmod.util.CodeBlockPaths.iconsDir();
                if (java.nio.file.Files.isDirectory(dir)) {
                    try (java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.list(dir)) {
                        boolean first = true;
                        for (java.nio.file.Path p : (Iterable<java.nio.file.Path>) s::iterator) {
                            String n = p.getFileName().toString().toLowerCase();
                            if (!(n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg")
                                    || n.endsWith(".gif") || n.endsWith(".bmp"))) continue;
                            if (!first) json.append(",");
                            first = false;
                            json.append("{\"name\":").append(jsonStringLit(p.getFileName().toString())).append("}");
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            json.append("]");
            send(out, 200, "application/json; charset=utf-8", json.toString().getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/regionSelect/start")) {
            // V3.35 编辑器「框选区域」：MC 窗口置前并开框选界面。回显 start 状态由 /regionSelect/status 查询。
            Minecraft.getInstance().execute(() -> {
                try {
                    Minecraft mc = Minecraft.getInstance();
                    codeblockmod.client.RegionSelectSession.begin();
                    ForegroundHelper.bringToFront(mc.getWindow().handle());
                } catch (Throwable ignored) {
                }
                Minecraft.getInstance().setScreenAndShow(new codeblockmod.client.RegionSelectScreen());
            });
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/regionSelect/status")) {
            // 框选状态轮询：selecting/done(带参数)/canceled/idle
            String json;
            codeblockmod.client.RegionSelectSession.State st = codeblockmod.client.RegionSelectSession.get();
            switch (st) {
                case SELECTING:
                    json = "{\"state\":\"selecting\"}";
                    break;
                case DONE: {
                    int[] wp = codeblockmod.client.RegionSelectSession.warp;
                    StringBuilder w = new StringBuilder();
                    if (wp != null) {
                        // V3.40 8 点（16 数）；防御旧 4 点（8 数）原样输出
                        int wn = Math.min(wp.length / 2, 8) * 2;
                        for (int i = 0; i < wn; i++) {
                            if (i > 0) w.append(',');
                            w.append(wp[i]);
                        }
                    }
                    int[] lp = codeblockmod.client.RegionSelectSession.lasso;
                    StringBuilder l = new StringBuilder();
                    if (lp != null && lp.length >= 6) {
                        for (int i = 0; i < lp.length; i++) {
                            if (i > 0) l.append(',');
                            l.append(lp[i]);
                        }
                    }
                    json = "{\"state\":\"done\",\"x\":" + codeblockmod.client.RegionSelectSession.x
                            + ",\"y\":" + codeblockmod.client.RegionSelectSession.y
                            + ",\"w\":" + codeblockmod.client.RegionSelectSession.w
                            + ",\"h\":" + codeblockmod.client.RegionSelectSession.h
                            + ",\"rot\":" + codeblockmod.client.RegionSelectSession.rot
                            + ",\"mirror\":" + codeblockmod.client.RegionSelectSession.mirror
                            + ",\"warp\":" + jsonStringLit(w.toString())
                            + ",\"lasso\":" + jsonStringLit(l.toString()) + "}";
                    codeblockmod.client.RegionSelectSession.reset(); // 读走即复位（下次 start 全新会话）
                    break;
                }
                case CANCELED:
                    json = "{\"state\":\"canceled\"}";
                    codeblockmod.client.RegionSelectSession.reset();
                    break;
                default:
                    json = "{\"state\":\"idle\"}";
                    break;
            }
            send(out, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/rename")) {
            // 编辑器改名：id=旧名，name=新名；在客户端线程转服务端执行（需访问世界与文件）
            final String rid = queryParam(query, "id");
            final String rname = queryParam(query, "name");
            if (rid != null && !rid.isEmpty() && rname != null && !rname.isEmpty()) {
                Minecraft.getInstance().execute(() -> CodeBlockModClient.renameBlock(rid, rname));
            }
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/cmdconfig") && "GET".equalsIgnoreCase(method)) {
            // 编辑器读取命令配置（命令文本 + 模式 + 是否始终激活）
            String cid = queryParam(query, "id");
            String json = CodeBlockModClient.loadCmdConfig(cid);
            send(out, 200, "application/json; charset=utf-8", json.getBytes(StandardCharsets.UTF_8));
        } else if (path.equals("/cmdconfig") && "POST".equalsIgnoreCase(method)) {
            // 编辑器保存命令配置：写文件 + 通知服务端更新方块实体
            String cid = jsonString(body, "id");
            String cmd = jsonString(body, "command");
            String modeStr = jsonString(body, "mode");
            String autoStr = jsonString(body, "auto");
            int mode = "1".equals(modeStr) ? 1 : 0;
            boolean auto = "true".equalsIgnoreCase(autoStr);
            if (cid != null && !cid.isEmpty()) {
                CodeBlockModClient.saveCmdConfig(cid, cmd == null ? "" : cmd, mode, auto);
            }
            send(out, 200, "text/plain; charset=utf-8", "OK".getBytes(StandardCharsets.UTF_8));
        } else {
            send(out, 404, "text/plain; charset=utf-8", "404".getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder(128);
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                break;
            }
            if (c != '\r') {
                sb.append((char) c);
            }
        }
        if (c == -1 && sb.length() == 0) {
            return null;
        }
        return sb.toString();
    }

    private byte[] readResource(String res) {
        try (InputStream in = LocalServer.class.getResourceAsStream(res)) {
            return in == null ? null : in.readAllBytes();
        } catch (Exception e) {
            return null;
        }
    }

    private void send(OutputStream out, int code, String type, byte[] data) throws IOException {
        String status = code == 200 ? "200 OK" : (code == 404 ? "404 Not Found" : code + " Error");
        String head = "HTTP/1.1 " + status + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + data.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.UTF_8));
        out.write(data);
        out.flush();
    }

    /** 把任意字符串转成 JSON 字符串字面量（含转义双引号、反斜杠、控制字符）。 */
    static String jsonStringLit(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    /** 取 query 里的参数，只做 percent 解码（不把 + 当空格，避免破坏源码里的加号）。 */
    static String queryParam(String query, String key) {
        if (query == null || query.isEmpty()) {
            return "";
        }
        for (String kv : query.split("&")) {
            int eq = kv.indexOf('=');
            String k = eq < 0 ? kv : kv.substring(0, eq);
            if (k.equals(key)) {
                return percentDecode(eq < 0 ? "" : kv.substring(eq + 1));
            }
        }
        return "";
    }

    static String percentDecode(String s) {
        if (s.indexOf('%') < 0) {
            return s;
        }
        byte[] buf = new byte[s.length()];
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '%' && i + 2 < s.length()) {
                int hi = Character.digit(s.charAt(i + 1), 16);
                int lo = Character.digit(s.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    buf[n++] = (byte) ((hi << 4) + lo);
                    i += 2;
                    continue;
                }
            }
            buf[n++] = (byte) ch;
        }
        return new String(buf, 0, n, StandardCharsets.UTF_8);
    }

    /**
     * 从 JSON 文本中取出指定字符串字段（前端用 JSON.stringify 提交，
     * 源码里的换行、引号、反斜杠都被转义过，这里按 JSON 规则还原）。
     */
    static String jsonString(String json, String key) {
        if (json == null) {
            return null;
        }
        String needle = "\"" + key + "\"";
        int k = json.indexOf(needle);
        if (k < 0) {
            return null;
        }
        int i = k + needle.length();
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        if (i >= json.length() || json.charAt(i) != ':') {
            return null;
        }
        i++;
        while (i < json.length() && Character.isWhitespace(json.charAt(i))) {
            i++;
        }
        if (i >= json.length() || json.charAt(i) != '"') {
            return null;
        }
        i++;
        StringBuilder sb = new StringBuilder();
        while (i < json.length()) {
            char c = json.charAt(i++);
            if (c == '"') {
                return sb.toString();
            }
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            if (i >= json.length()) {
                break;
            }
            char e = json.charAt(i++);
            switch (e) {
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                case 't' -> sb.append('\t');
                case 'b' -> sb.append('\b');
                case 'f' -> sb.append('\f');
                case '"' -> sb.append('"');
                case '\\' -> sb.append('\\');
                case '/' -> sb.append('/');
                case 'u' -> {
                    if (i + 4 <= json.length()) {
                        try {
                            sb.append((char) Integer.parseInt(json.substring(i, i + 4), 16));
                        } catch (Exception ignored) {
                        }
                        i += 4;
                    }
                }
                default -> sb.append(e);
            }
        }
        return sb.toString();
    }
}
