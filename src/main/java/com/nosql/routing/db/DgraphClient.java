package com.nosql.routing.db;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Client kết nối tới Dgraph Alpha thông qua HTTP API (mặc định port 8080).
 * Tương đương lớp DgraphService trong phiên bản Python (app/db.py).
 */
@Service
public class DgraphClient {

    private final String baseUrl;
    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    public DgraphClient(
            @Value("${dgraph.host:localhost}") String host,
            @Value("${dgraph.http-port:8080}") String httpPort,
            ObjectMapper objectMapper) {
        this.baseUrl = "http://" + host + ":" + httpPort;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        this.objectMapper = objectMapper;
    }

    public ObjectMapper getObjectMapper() {
        return objectMapper;
    }

    /**
     * Thực thi truy vấn DQL read-only qua /query.
     * Trả về node "data" bên trong response JSON của Dgraph.
     */
    public JsonNode query(String dqlQuery) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/query"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/dql")
                    .POST(HttpRequest.BodyPublishers.ofString(dqlQuery, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 400) {
                throw new RuntimeException("Lỗi HTTP từ Dgraph (" + response.statusCode() + "): " + response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            if (root.has("errors") && root.get("errors").isArray() && !root.get("errors").isEmpty()) {
                throw new RuntimeException("Lỗi truy vấn DQL: " + root.get("errors").toString());
            }
            return root.path("data");
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Không thể kết nối tới CSDL Dgraph (" + baseUrl + "): " + e.getMessage(), e);
        }
    }

    /**
     * Thực thi mutation JSON (set và/hoặc delete) với commitNow=true qua /mutate.
     * Trả về node "data" (chứa "uids" khi tạo node blank _:...).
     */
    public JsonNode mutate(Object setObj, Object delObj) {
        try {
            ObjectNode payload = objectMapper.createObjectNode();
            if (setObj != null) {
                payload.set("set", objectMapper.valueToTree(setObj));
            }
            if (delObj != null) {
                payload.set("delete", objectMapper.valueToTree(delObj));
            }

            String jsonBody = objectMapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/mutate?commitNow=true"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 400) {
                throw new RuntimeException("Lỗi HTTP mutation Dgraph (" + response.statusCode() + "): " + response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            if (root.has("errors") && root.get("errors").isArray() && !root.get("errors").isEmpty()) {
                throw new RuntimeException("Lỗi mutation Dgraph: " + root.get("errors").toString());
            }
            return root.path("data");
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Không thể ghi dữ liệu tới CSDL Dgraph (" + baseUrl + "): " + e.getMessage(), e);
        }
    }

    public JsonNode mutateSet(Object setObj) {
        return mutate(setObj, null);
    }

    public JsonNode mutateDelete(Object delObj) {
        return mutate(null, delObj);
    }

    /**
     * Khởi tạo hoặc cập nhật Schema trên Dgraph qua /alter.
     */
    public void alterSchema(String schema) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/alter"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "text/plain; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(schema, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 400) {
                throw new RuntimeException("Lỗi HTTP alter schema (" + response.statusCode() + "): " + response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            if (root.has("errors") && root.get("errors").isArray() && !root.get("errors").isEmpty()) {
                throw new RuntimeException("Lỗi alter schema Dgraph: " + root.get("errors").toString());
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Lỗi khi alter schema Dgraph: " + e.getMessage(), e);
        }
    }

    /**
     * Xóa toàn bộ dữ liệu và schema cũ (Drop All) qua /alter.
     */
    public void dropAll() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/alter"))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString("{\"drop_all\": true}", StandardCharsets.UTF_8))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 400) {
                throw new RuntimeException("Lỗi HTTP drop_all (" + response.statusCode() + "): " + response.body());
            }

            JsonNode root = objectMapper.readTree(response.body());
            if (root.has("errors") && root.get("errors").isArray() && !root.get("errors").isEmpty()) {
                throw new RuntimeException("Lỗi drop_all Dgraph: " + root.get("errors").toString());
            }
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Lỗi khi xóa toàn bộ dữ liệu Dgraph: " + e.getMessage(), e);
        }
    }

    public static String escapeDql(String input) {
        if (input == null) {
            return "";
        }
        return input.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
