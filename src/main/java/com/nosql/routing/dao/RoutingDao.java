package com.nosql.routing.dao;

import com.fasterxml.jackson.databind.JsonNode;
import com.nosql.routing.db.DgraphClient;
import com.nosql.routing.util.JsonHelper;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class RoutingDao {

    private final DgraphClient dgraph;

    public RoutingDao(DgraphClient dgraph) {
        this.dgraph = dgraph;
    }

    public List<Map<String, Object>> getEscalationChain(String lecturerUid) {
        String safeUid = DgraphClient.escapeDql(lecturerUid);
        String q = String.format("""
                {
                  chain(func: uid(%s)) @recurse(depth: 5) {
                    uid
                    name
                    title
                    email
                    phone
                    location
                    escalates_to
                    has_channel {
                      channel_type
                      channel_value
                      visibility
                      active_days
                      start_time
                      end_time
                    }
                  }
                }
                """, safeUid);

        JsonNode data = dgraph.query(q);
        // Lưu ý: @recurse trả về cây lồng nhau qua escalates_to; ta flatten chuỗi giống cấu trúc chain
        List<Map<String, Object>> rootList = JsonHelper.toMapList(data.path("chain"));
        List<Map<String, Object>> flatChain = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        if (!rootList.isEmpty()) {
            flattenEscalation(rootList.get(0), flatChain, visited);
        }
        return flatChain;
    }

    private void flattenEscalation(Map<String, Object> node, List<Map<String, Object>> out, Set<String> visited) {
        if (node == null) return;
        String uid = JsonHelper.str(node, "uid", null);
        if (uid != null && !visited.add(uid)) {
            return;
        }
        out.add(node);
        Map<String, Object> next = JsonHelper.firstMap(node.get("escalates_to"));
        if (next != null) {
            flattenEscalation(next, out, visited);
        }
    }

    public List<Map<String, Object>> getColleagueSubstitutes(String lecturerUid) {
        String safeUid = DgraphClient.escapeDql(lecturerUid);
        String q = String.format("""
                {
                  var(func: uid(%s)) {
                    ~taught_by {
                      of_subject {
                        Subjects as uid
                      }
                    }
                  }

                  colleagues(func: type(Lecturer)) @filter(not(uid(%s))) {
                    uid
                    code
                    name
                    email
                    title
                    ~taught_by @filter(uid_in(of_subject, uid(Subjects))) {
                      of_subject {
                        code
                        name
                      }
                    }
                    has_channel {
                      channel_type
                      channel_value
                      visibility
                    }
                  }
                }
                """, safeUid, safeUid);

        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> raw = JsonHelper.toMapList(data.path("colleagues"));
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> c : raw) {
            List<Map<String, Object>> sections = JsonHelper.asMapList(c.get("~taught_by"));
            if (!sections.isEmpty()) {
                for (Map<String, Object> s : sections) {
                    s.put("of_subject", JsonHelper.firstMap(s.get("of_subject")));
                }
                c.put("taught_sections", sections);
                result.add(c);
            }
        }
        return result;
    }

    public List<Map<String, Object>> searchTopics(String keyword) {
        String funcExpr;
        if (keyword != null && !keyword.isBlank()) {
            funcExpr = "anyofterms(topic_name, \"" + DgraphClient.escapeDql(keyword.trim()) + "\")";
        } else {
            funcExpr = "type(Topic)";
        }

        String q = String.format("""
                {
                  topics(func: %s) @filter(type(Topic)) {
                    uid
                    topic_name
                    description
                    handles {
                      uid
                      code
                      name
                      title
                      email
                      phone
                      location
                      belongs_to {
                        name
                        ~has_major {
                          code
                          name
                        }
                      }
                      has_channel {
                        channel_type
                        channel_value
                        visibility
                        active_days
                        start_time
                        end_time
                      }
                    }
                  }
                }
                """, funcExpr);

        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> topics = JsonHelper.toMapList(data.path("topics"));
        for (Map<String, Object> t : topics) {
            List<Map<String, Object>> handles = JsonHelper.asMapList(t.get("handles"));
            List<String> handleUids = new ArrayList<>();
            for (Map<String, Object> h : handles) {
                Object uid = h.get("uid");
                if (uid != null) handleUids.add(String.valueOf(uid));
            }
            t.put("handles", handles);
            t.put("handle_uids", handleUids);
        }
        return topics;
    }

    public List<Map<String, Object>> searchTopics() {
        return searchTopics("");
    }

    public String createTopic(String topicName, String description, List<String> handlerUids) {
        Map<String, Object> mutation = new LinkedHashMap<>();
        mutation.put("uid", "_:new_topic");
        mutation.put("dgraph.type", "Topic");
        mutation.put("topic_name", topicName != null ? topicName.trim() : "");
        mutation.put("description", description != null ? description.trim() : "");
        if (handlerUids != null && !handlerUids.isEmpty()) {
            List<Map<String, String>> handles = new ArrayList<>();
            for (String u : handlerUids) {
                if (u != null && !u.isBlank()) {
                    handles.add(Map.of("uid", u));
                }
            }
            if (!handles.isEmpty()) {
                mutation.put("handles", handles);
            }
        }
        JsonNode res = dgraph.mutateSet(mutation);
        return res.path("uids").path("new_topic").asText(null);
    }

    public void updateTopic(String topicUid, String topicName, String description, List<String> handlerUids) {
        // Xóa các cạnh handles cũ trước khi gán danh sách mới
        Map<String, Object> delObj = new LinkedHashMap<>();
        delObj.put("uid", topicUid);
        delObj.put("handles", null);

        Map<String, Object> setObj = new LinkedHashMap<>();
        setObj.put("uid", topicUid);
        setObj.put("topic_name", topicName != null ? topicName.trim() : "");
        setObj.put("description", description != null ? description.trim() : "");

        List<Map<String, String>> handles = new ArrayList<>();
        if (handlerUids != null) {
            for (String u : handlerUids) {
                if (u != null && !u.isBlank()) {
                    handles.add(Map.of("uid", u));
                }
            }
        }
        if (!handles.isEmpty()) {
            setObj.put("handles", handles);
        }

        dgraph.mutate(setObj, delObj);
    }

    public void deleteTopic(String topicUid) {
        dgraph.mutateDelete(Map.of("uid", topicUid));
    }
}
