package cn.com.vastbase.vastcortex.support;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 业务面 URL Base（{@code scheme://host:server.port/api/v1}）。
 * 端口取自可配的 {@code server.port}，避免开发态被 Vite 5173 误导。
 */
@Component
public class PublicApiBaseResolver {

    private static final String API_V1_PATH = "/api/v1";
    private static final String GATEWAY_V1_PATH = "/v1";

    private final int serverPort;

    public PublicApiBaseResolver(@Value("${server.port}") int serverPort) {
        this.serverPort = serverPort;
    }

    public String resolve(HttpServletRequest request) {
        String scheme = "http";
        String host = "localhost";
        if (request != null) {
            if (request.getScheme() != null && !request.getScheme().isBlank()) {
                scheme = request.getScheme();
            }
            if (request.getServerName() != null && !request.getServerName().isBlank()) {
                host = request.getServerName();
            }
        }
        return formatBase(scheme, host, serverPort);
    }

    /** 模型网关基址，固定指向本服务的 {@code /v1}，不回传上游地址。 */
    public String resolveGatewayBase(HttpServletRequest request) {
        String scheme = "http";
        String host = "localhost";
        if (request != null) {
            if (request.getScheme() != null && !request.getScheme().isBlank()) {
                scheme = request.getScheme();
            }
            if (request.getServerName() != null && !request.getServerName().isBlank()) {
                host = request.getServerName();
            }
        }
        return formatGatewayBase(scheme, host, serverPort);
    }

    static String formatBase(String scheme, String host, int port) {
        boolean omitPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        if (omitPort) {
            return scheme + "://" + host + API_V1_PATH;
        }
        return scheme + "://" + host + ":" + port + API_V1_PATH;
    }

    static String formatGatewayBase(String scheme, String host, int port) {
        boolean omitPort = ("http".equalsIgnoreCase(scheme) && port == 80)
                || ("https".equalsIgnoreCase(scheme) && port == 443);
        if (omitPort) {
            return scheme + "://" + host + GATEWAY_V1_PATH;
        }
        return scheme + "://" + host + ":" + port + GATEWAY_V1_PATH;
    }
}
