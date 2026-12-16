package cn.com.vastbase.vastcortex.llm.support;

import cn.com.vastbase.vastcortex.common.exception.VastCortexBadRequestException;
import cn.com.vastbase.vastcortex.common.utils.HttpUtils;
import cn.com.vastbase.vastcortex.common.utils.JsonUtils;
import cn.com.vastbase.vastcortex.llm.model.OcrStyle;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * OCR 探针 / 网关共用：内置小图、multipart 组包、厂商信封解析、chat.completion 归一。
 */
public final class OcrUpstreamSupport {

    /** 1×1 透明 PNG。 */
    private static final byte[] TINY_PNG_BYTES = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    private static final String TINY_PNG_DATA_URL =
            "data:image/png;base64," + Base64.getEncoder().encodeToString(TINY_PNG_BYTES);

    private static final String PROBE_PROMPT = "OCR:";
    private static final String PROBE_FILENAME = "probe.png";
    private static final String PROBE_CONTENT_TYPE = "image/png";
    /** openai 探针 max_tokens；过小可能被 reasoning/OCR 模型打满后 content 仍空。 */
    private static final int OPENAI_PROBE_MAX_TOKENS = 256;
    private static final int PROBE_BODY_PREVIEW_MAX_CHARS = 256;

    /** 代拉远程图片 / data URL 解码后的默认上限（字节）。 */
    public static final int IMAGE_FETCH_MAX_BYTES = 8 * 1024 * 1024;

    /** 代拉图片未指定读超时时的默认值。 */
    public static final Duration IMAGE_FETCH_DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    private static final int IMAGE_READ_BUFFER_BYTES = 8192;
    private static final int MULTIPART_STATUS_OK = 200;

    private OcrUpstreamSupport() {
    }

    public static byte[] tinyPngBytes() {
        return TINY_PNG_BYTES.clone();
    }

    public static String tinyPngDataUrl() {
        return TINY_PNG_DATA_URL;
    }

    /** multipart 表单字段名；空白回落默认 {@code file}。 */
    public static String resolveMultipartFieldName(String fieldName) {
        if (fieldName == null || fieldName.isBlank()) {
            return OcrStyle.DEFAULT_MULTIPART_FIELD;
        }
        return fieldName.trim();
    }

    public static String buildOpenaiProbeJson(String model) {
        return buildOpenaiImageJson(model, TINY_PNG_DATA_URL, PROBE_PROMPT, OPENAI_PROBE_MAX_TOKENS);
    }

    /**
     * openai 多模态识别请求：一张 data URL 图加一段提示。
     */
    public static String buildOpenaiImageJson(String model, String imageDataUrl, String prompt, int maxTokens) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("model", model == null ? "" : model);
        root.put("temperature", 0.0d);
        root.put("max_tokens", maxTokens);
        root.put("messages", List.of(userImageMessage(imageDataUrl, prompt)));
        return JsonUtils.toJson(root);
    }

    private static Map<String, Object> userImageMessage(String imageDataUrl, String prompt) {
        List<Map<String, Object>> content = new ArrayList<>();
        Map<String, Object> imagePart = new LinkedHashMap<>();
        imagePart.put("type", "image_url");
        Map<String, Object> imageUrl = new LinkedHashMap<>();
        imageUrl.put("url", imageDataUrl == null ? "" : imageDataUrl);
        imagePart.put("image_url", imageUrl);
        content.add(imagePart);
        Map<String, Object> textPart = new LinkedHashMap<>();
        textPart.put("type", "text");
        textPart.put("text", prompt == null ? "" : prompt);
        content.add(textPart);
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "user");
        message.put("content", content);
        return message;
    }

    public static MultipartPayload buildMultipart(String fieldName, byte[] fileBytes, String filename, String contentType) {
        String field = resolveMultipartFieldName(fieldName);
        String name = filename == null || filename.isBlank() ? PROBE_FILENAME : filename;
        String ctype = contentType == null || contentType.isBlank() ? PROBE_CONTENT_TYPE : contentType;
        String boundary = "----VastCortexOcr" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            String preamble = "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + field + "\"; filename=\"" + name + "\"\r\n"
                    + "Content-Type: " + ctype + "\r\n\r\n";
            out.write(preamble.getBytes(StandardCharsets.UTF_8));
            out.write(fileBytes == null ? new byte[0] : fileBytes);
            out.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("failed to build multipart body", e);
        }
        return new MultipartPayload(out.toByteArray(), "multipart/form-data; boundary=" + boundary);
    }

    public static MultipartPayload buildProbeMultipart(String fieldName) {
        return buildMultipart(fieldName, TINY_PNG_BYTES, PROBE_FILENAME, PROBE_CONTENT_TYPE);
    }

    /**
     * 从 OpenAI 多模态 messages 抽出首张 image_url。
     */
    public static String firstImageUrl(Map<String, Object> requestRoot) {
        if (requestRoot == null) {
            throw new VastCortexBadRequestException("OCR request body is required");
        }
        Object messagesObj = requestRoot.get("messages");
        if (!(messagesObj instanceof List<?> messages) || messages.isEmpty()) {
            throw new VastCortexBadRequestException("OCR messages is required");
        }
        for (Object messageObj : messages) {
            String url = firstImageUrlInMessage(messageObj);
            if (url != null) {
                return url;
            }
        }
        throw new VastCortexBadRequestException("OCR request must include an image_url part");
    }

    private static String firstImageUrlInMessage(Object messageObj) {
        if (!(messageObj instanceof Map<?, ?> message)) {
            return null;
        }
        Object contentObj = message.get("content");
        if (!(contentObj instanceof List<?> parts)) {
            return null;
        }
        for (Object partObj : parts) {
            String url = imageUrlFromPart(partObj);
            if (url != null) {
                return url;
            }
        }
        return null;
    }

    private static String imageUrlFromPart(Object partObj) {
        if (!(partObj instanceof Map<?, ?> part)) {
            return null;
        }
        Object type = part.get("type");
        if (type == null || !"image_url".equals(type.toString())) {
            return null;
        }
        Object imageUrlObj = part.get("image_url");
        if (!(imageUrlObj instanceof Map<?, ?> imageUrl)) {
            return null;
        }
        Object urlObj = imageUrl.get("url");
        if (urlObj == null) {
            return null;
        }
        String url = urlObj.toString().trim();
        if (url.isEmpty()) {
            return null;
        }
        return url;
    }

    public static DecodedImage decodeImageUrl(HttpClient client, String imageUrl, Duration readTimeout)
            throws IOException, InterruptedException {
        if (imageUrl == null || imageUrl.isBlank()) {
            throw new VastCortexBadRequestException("image url is blank");
        }
        String trimmed = imageUrl.trim();
        if (trimmed.startsWith("data:")) {
            return decodeDataUrl(trimmed);
        }
        String lower = trimmed.toLowerCase();
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            throw new VastCortexBadRequestException("unsupported image url scheme");
        }
        return fetchImageBytes(client, trimmed, readTimeout);
    }

    public static DecodedImage fetchImageBytes(HttpClient client, String url, Duration readTimeout)
            throws IOException, InterruptedException {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw new VastCortexBadRequestException("invalid image url");
        }
        Duration timeout = readTimeout == null ? IMAGE_FETCH_DEFAULT_TIMEOUT : readTimeout;
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(timeout)
                .GET()
                .build();
        HttpResponse<InputStream> response =
                client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (!HttpUtils.is2xx(response.statusCode())) {
            closeQuietly(response.body());
            throw new VastCortexBadRequestException("failed to fetch image: HTTP " + response.statusCode());
        }
        Optional<String> contentLength = response.headers().firstValue("Content-Length");
        if (contentLength.isPresent()) {
            try {
                long declared = Long.parseLong(contentLength.get().trim());
                if (declared > IMAGE_FETCH_MAX_BYTES) {
                    closeQuietly(response.body());
                    throw new VastCortexBadRequestException("image exceeds max size");
                }
            } catch (NumberFormatException ignored) {
                // 无合法 Content-Length 时边读边计
            }
        }
        byte[] body;
        try (InputStream in = response.body()) {
            body = readLimited(in, IMAGE_FETCH_MAX_BYTES);
        }
        String contentType = response.headers().firstValue("Content-Type").orElse("application/octet-stream");
        String filename = "image.bin";
        if (contentType.contains("png")) {
            filename = "image.png";
        } else if (contentType.contains("jpeg") || contentType.contains("jpg")) {
            filename = "image.jpg";
        } else if (contentType.contains("pdf")) {
            filename = "document.pdf";
        }
        return new DecodedImage(body, filename, contentType.split(";", 2)[0].trim());
    }

    public static DecodedImage decodeDataUrl(String dataUrl) {
        int comma = dataUrl.indexOf(',');
        if (comma < 0) {
            throw new VastCortexBadRequestException("invalid data url");
        }
        String meta = dataUrl.substring(5, comma);
        String payload = dataUrl.substring(comma + 1);
        boolean base64 = meta.endsWith(";base64");
        if (!base64) {
            // percent-encoded data URL 生态几乎不用；URLDecoder 的 +→空格 也不适合
            throw new VastCortexBadRequestException("data url must be base64 encoded");
        }
        String mime = meta.substring(0, meta.length() - ";base64".length());
        if (mime.isBlank()) {
            mime = "application/octet-stream";
        }
        // Base64 解码后约 3/4 长度；先按编码长度粗估，避免超大 payload 先解再拒
        long estimated = (payload.length() * 3L) / 4L;
        if (estimated > IMAGE_FETCH_MAX_BYTES) {
            throw new VastCortexBadRequestException("image exceeds max size");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(payload);
        } catch (IllegalArgumentException e) {
            throw new VastCortexBadRequestException("invalid data url base64");
        }
        if (bytes.length > IMAGE_FETCH_MAX_BYTES) {
            throw new VastCortexBadRequestException("image exceeds max size");
        }
        String filename = "image.bin";
        if (mime.contains("png")) {
            filename = "image.png";
        } else if (mime.contains("jpeg") || mime.contains("jpg")) {
            filename = "image.jpg";
        } else if (mime.contains("pdf")) {
            filename = "document.pdf";
        }
        return new DecodedImage(bytes, filename, mime);
    }

    /**
     * 解析厂商信封。
     * <p>
     * 成功：status==200 且 data 为对象、pre 可归一（允许空串 / 空列表）；
     * 业务失败：可解析信封但 status!=200；
     * 不可解析：非 JSON / 缺 status / data 非对象 / pre 缺失无法归一。
     * <p>
     * 内置探针图是 1×1 透明 PNG，上游常回 {@code pre:[]}（无字可识别），
     * 与 {@link #openaiProbeBodyOk} 一样不能因空识别文本判失败，否则假失败。
     */
    public static MultipartEnvelopeResult parseMultipartEnvelope(String body) {
        Map<String, Object> root = JsonUtils.parseJsonObject(body);
        if (root.isEmpty()) {
            return MultipartEnvelopeResult.unparseable();
        }
        Object statusObj = root.get("status");
        if (statusObj == null) {
            return MultipartEnvelopeResult.unparseable();
        }
        int status = -1;
        if (statusObj instanceof Number n) {
            status = n.intValue();
        } else {
            try {
                status = Integer.parseInt(statusObj.toString().trim());
            } catch (NumberFormatException e) {
                return MultipartEnvelopeResult.unparseable();
            }
        }
        String message = null;
        Object messageObj = root.get("message");
        if (messageObj != null) {
            String m = messageObj.toString().trim();
            if (!m.isEmpty()) {
                message = m;
            }
        }
        if (status != MULTIPART_STATUS_OK) {
            return MultipartEnvelopeResult.businessFailure(status, message == null ? "upstream business error" : message);
        }
        Object dataObj = root.get("data");
        if (!(dataObj instanceof Map<?, ?> data)) {
            return MultipartEnvelopeResult.unparseable();
        }
        Object pre = data.get("pre");
        String text = normalizePre(pre);
        if (text == null) {
            return MultipartEnvelopeResult.unparseable();
        }
        return MultipartEnvelopeResult.success(text);
    }

    /**
     * 将 data.pre 归一为可读文本。
     * <p>
     * 启发式：若字符串整体形如 {@code ['a','b']} / {@code ["a","b"]}，按字符串化 list 拆开换行；
     * 无法可靠区分「字符串化 list」与「恰好该形态的识别原文」，取舍见 design / manual。
     */
    public static String normalizePre(Object pre) {
        if (pre == null) {
            return null;
        }
        if (pre instanceof List<?> list) {
            StringBuilder sb = new StringBuilder();
            for (Object item : list) {
                if (item == null) {
                    continue;
                }
                if (!sb.isEmpty()) {
                    sb.append('\n');
                }
                sb.append(item);
            }
            return sb.toString();
        }
        String raw = pre.toString();
        String trimmed = raw.trim();
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            String inner = trimmed.substring(1, trimmed.length() - 1).trim();
            if (inner.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder();
            boolean inQuote = false;
            char quote = 0;
            StringBuilder token = new StringBuilder();
            for (int i = 0; i < inner.length(); i++) {
                char c = inner.charAt(i);
                if (!inQuote && (c == '\'' || c == '"')) {
                    inQuote = true;
                    quote = c;
                    continue;
                }
                if (inQuote && c == quote) {
                    inQuote = false;
                    if (!sb.isEmpty()) {
                        sb.append('\n');
                    }
                    sb.append(token);
                    token.setLength(0);
                    continue;
                }
                if (inQuote) {
                    token.append(c);
                }
            }
            if (!sb.isEmpty()) {
                return sb.toString();
            }
        }
        return raw;
    }

    public static String toChatCompletionJson(String model, String content) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("id", "ocr-" + UUID.randomUUID());
        root.put("object", "chat.completion");
        root.put("created", System.currentTimeMillis() / 1000L);
        root.put("model", model == null ? "" : model);
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("role", "assistant");
        message.put("content", content == null ? "" : content);
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("index", 0);
        choice.put("message", message);
        choice.put("finish_reason", "stop");
        root.put("choices", List.of(choice));
        return JsonUtils.toJson(root);
    }

    /**
     * openai OCR 探针：有非空 {@code choices[0].message} 即视为连通。
     * <p>
     * 内置探针图是 1×1 透明 PNG，上游常返回空字符串 content（无字可识别），
     * 不能按 chat 探针要求「非空白 content」，否则假失败。
     */
    /**
     * 取出 chat.completion 的 {@code choices[0].message.content}。
     * 结构缺失返回 null；content 为空串则返回空串。
     */
    public static String chatCompletionContent(String body) {
        Map<String, Object> root = JsonUtils.parseJsonObject(body);
        Object choicesObj = root.get("choices");
        if (!(choicesObj instanceof List<?> choices) || choices.isEmpty()) {
            return null;
        }
        Object first = choices.get(0);
        if (!(first instanceof Map<?, ?> choice)) {
            return null;
        }
        Object messageObj = choice.get("message");
        if (!(messageObj instanceof Map<?, ?> message)) {
            return null;
        }
        return contentText(message.get("content"));
    }

    private static String contentText(Object content) {
        if (content == null) {
            return null;
        }
        if (content instanceof String text) {
            return text;
        }
        if (content instanceof List<?> parts) {
            StringBuilder sb = new StringBuilder();
            for (Object part : parts) {
                if (!(part instanceof Map<?, ?> map)) {
                    continue;
                }
                Object text = map.get("text");
                if (text == null) {
                    continue;
                }
                if (!sb.isEmpty()) {
                    sb.append('\n');
                }
                sb.append(text);
            }
            return sb.toString();
        }
        return content.toString();
    }

    public static boolean openaiProbeBodyOk(String body) {
        Map<String, Object> root = JsonUtils.parseJsonObject(body);
        if (root.isEmpty()) {
            return false;
        }
        Object choicesObj = root.get("choices");
        if (!(choicesObj instanceof List<?> choices) || choices.isEmpty()) {
            return false;
        }
        Object first = choices.get(0);
        if (!(first instanceof Map<?, ?> choice)) {
            return false;
        }
        Object messageObj = choice.get("message");
        return messageObj instanceof Map<?, ?>;
    }

    /** 探针失败时截断上游 body，便于落库/日志。 */
    public static String probeBodyPreview(String body) {
        if (body == null || body.isBlank()) {
            return "";
        }
        String trimmed = body.trim();
        if (trimmed.length() <= PROBE_BODY_PREVIEW_MAX_CHARS) {
            return trimmed;
        }
        return trimmed.substring(0, PROBE_BODY_PREVIEW_MAX_CHARS);
    }

    private static byte[] readLimited(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[IMAGE_READ_BUFFER_BYTES];
        int total = 0;
        int n;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > maxBytes) {
                throw new VastCortexBadRequestException("image exceeds max size");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static void closeQuietly(InputStream in) {
        if (in == null) {
            return;
        }
        try {
            in.close();
        } catch (IOException ignored) {
            // ignore
        }
    }

    public record MultipartPayload(byte[] body, String contentType) {
    }

    public record DecodedImage(byte[] bytes, String filename, String contentType) {
    }

    /**
     * 厂商 multipart 响应解析结果。
     */
    public static final class MultipartEnvelopeResult {

        public enum Kind {
            SUCCESS,
            BUSINESS_FAILURE,
            UNPARSEABLE
        }

        private final Kind kind;
        private final String text;
        private final int upstreamStatus;
        private final String message;

        private MultipartEnvelopeResult(Kind kind, String text, int upstreamStatus, String message) {
            this.kind = kind;
            this.text = text;
            this.upstreamStatus = upstreamStatus;
            this.message = message;
        }

        public static MultipartEnvelopeResult success(String text) {
            return new MultipartEnvelopeResult(Kind.SUCCESS, text, MULTIPART_STATUS_OK, null);
        }

        public static MultipartEnvelopeResult businessFailure(int status, String message) {
            return new MultipartEnvelopeResult(Kind.BUSINESS_FAILURE, null, status, message);
        }

        public static MultipartEnvelopeResult unparseable() {
            return new MultipartEnvelopeResult(Kind.UNPARSEABLE, null, -1, null);
        }

        public Kind kind() {
            return kind;
        }

        public String text() {
            return text;
        }

        public int upstreamStatus() {
            return upstreamStatus;
        }

        public String message() {
            return message;
        }
    }
}
