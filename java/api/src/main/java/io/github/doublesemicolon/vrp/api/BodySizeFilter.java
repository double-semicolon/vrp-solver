package io.github.doublesemicolon.vrp.api;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 本文が大きすぎるリクエストを、読む前に断る。
 *
 * <p>顧客数の上限は JSON を読み終えてからでないと検査できないので、それだけでは巨大な本文を
 * 丸ごと読まされる。顧客 200 人のリクエストは数 KB なので、{@link #MAX_BYTES} を超える本文は
 * 中を見ずに 413 にする。長さを名乗らない本文 (chunked) も、上限を確かめられないので 411 で断る。
 */
@Component
public class BodySizeFilter extends OncePerRequestFilter {
    static final long MAX_BYTES = 64 * 1024;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if ("POST".equals(request.getMethod())) {
            long length = request.getContentLengthLong();
            if (length < 0) {
                reject(response, HttpServletResponse.SC_LENGTH_REQUIRED, "Content-Length が要る");
                return;
            }
            if (length > MAX_BYTES) {
                reject(response, HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
                        "本文が大きすぎる: " + length + " バイト (上限 " + MAX_BYTES + " バイト)");
                return;
            }
        }
        chain.doFilter(request, response);
    }

    private static void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        // メッセージは上の固定の文と数だけなので、JSON の文字列としてそのまま書ける
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
