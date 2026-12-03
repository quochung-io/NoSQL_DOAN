package com.nosql.routing.dao;

import com.fasterxml.jackson.databind.JsonNode;
import com.nosql.routing.db.DgraphClient;
import com.nosql.routing.util.JsonHelper;
import org.springframework.stereotype.Repository;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

@Repository
public class LogDao {

    private final DgraphClient dgraph;

    public LogDao(DgraphClient dgraph) {
        this.dgraph = dgraph;
    }

    public void recordAccess(String studentUid, String lecturerUid) {
        try {
            String nowStr = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'"));
            Map<String, Object> mutation = new LinkedHashMap<>();
            mutation.put("uid", "_:log_node");
            mutation.put("dgraph.type", "AccessLog");
            mutation.put("viewed_at", nowStr);
            mutation.put("viewed_by", Map.of("uid", studentUid));
            mutation.put("target", Map.of("uid", lecturerUid));
            dgraph.mutateSet(mutation);
        } catch (Exception e) {
            System.err.println("Lỗi ghi AccessLog: " + e.getMessage());
        }
    }

    public List<Map<String, Object>> getRecentLogs(int limit) {
        String q = String.format("""
                {
                  logs(func: type(AccessLog), orderdesc: viewed_at, first: %d) {
                    uid
                    viewed_at
                    viewed_by {
                      uid
                      username
                      full_name
                      role
                    }
                    target {
                      uid
                      code
                      name
                      email
                    }
                  }
                }
                """, limit);

        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> logs = JsonHelper.toMapList(data.path("logs"));

        for (Map<String, Object> l : logs) {
            Map<String, Object> vb = JsonHelper.firstMap(l.get("viewed_by"));
            if (vb != null) {
                l.put("viewer_username", JsonHelper.str(vb, "username", "-"));
                l.put("viewer_name", JsonHelper.str(vb, "full_name", "-"));
            } else {
                l.put("viewer_username", "-");
                l.put("viewer_name", "-");
            }

            Map<String, Object> tg = JsonHelper.firstMap(l.get("target"));
            if (tg != null) {
                l.put("target_name", JsonHelper.str(tg, "name", "-"));
                l.put("target_code", JsonHelper.str(tg, "code", "-"));
                l.put("target_email", JsonHelper.str(tg, "email", "-"));
            } else {
                l.put("target_name", "-");
                l.put("target_code", "-");
                l.put("target_email", "-");
            }
        }
        return logs;
    }

    public List<Map<String, Object>> getViewStatistics() {
        String q = """
                {
                  lecturers(func: type(Lecturer)) {
                    code
                    name
                    view_count: count(~target)
                  }
                }
                """;
        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> items = JsonHelper.toMapList(data.path("lecturers"));
        items.sort((a, b) -> {
            int ca = a.get("view_count") instanceof Number n ? n.intValue() : 0;
            int cb = b.get("view_count") instanceof Number n ? n.intValue() : 0;
            return Integer.compare(cb, ca);
        });
        return items;
    }
}
