package com.liangwj.spring.jmxConsole.http;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** 读取打包在 jar 中的前端文件 */
public class StaticFiles {

    private static final String ROOT = "jmx-console-ui";
    /** 只提供这些类型。目录没有扩展名，不会被当成文件读取 */
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8",
            "js", "text/javascript; charset=utf-8",
            "css", "text/css; charset=utf-8",
            "json", "application/json; charset=utf-8",
            "svg", "image/svg+xml",
            "png", "image/png",
            "ico", "image/x-icon",
            "woff2", "font/woff2");

    private final String root;

    public StaticFiles() {
        this(ROOT);
    }

    StaticFiles(String root) {
        this.root = root;
    }

    /** @param path 已解码的地址。不存在时抛出 404 */
    Content read(String path) throws IOException {
        boolean index = path.equals("/") || path.equals("/index.html");
        String file = index ? "/index.html" : path;
        String type = TYPES.get(file.substring(file.lastIndexOf('.') + 1));
        boolean safe = file.startsWith("/") && !file.contains("..") && !file.contains("//") && !file.contains("\\") && file.indexOf('\0') < 0;
        if (safe && type != null) {
            try (InputStream in = StaticFiles.class.getClassLoader().getResourceAsStream(root + file)) {
                if (in != null) return new Content(type, in.readAllBytes());
            }
        }
        if (index) {
            return new Content("text/plain; charset=utf-8", "这个 jar 中没有打包前端页面，构建时不要使用 -Dskip.frontend=true".getBytes(StandardCharsets.UTF_8));
        }
        throw new ApiException(404, "NOT_FOUND", "文件不存在");
    }
}
