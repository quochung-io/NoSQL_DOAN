package com.nosql.routing.dao;

import com.fasterxml.jackson.databind.JsonNode;
import com.nosql.routing.db.DgraphClient;
import com.nosql.routing.util.JsonHelper;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class GraphDao {

    private final DgraphClient dgraph;

    public GraphDao(DgraphClient dgraph) {
        this.dgraph = dgraph;
    }

    public Map<String, Object> getNetworkGraph() {
        String q = """
                {
                  faculties(func: type(Faculty)) {
                    uid
                    code
                    name
                    has_major {
                      uid
                      code
                      name
                      ~belongs_to {
                        uid
                        code
                        name
                        title
                        ~taught_by {
                          of_subject {
                            uid
                            code
                            name
                          }
                        }
                      }
                    }
                  }
                }
                """;
        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> faculties = JsonHelper.toMapList(data.path("faculties"));

        Map<String, Map<String, Object>> nodesMap = new LinkedHashMap<>();
        List<Map<String, Object>> edges = new ArrayList<>();

        for (Map<String, Object> f : faculties) {
            String fId = JsonHelper.str(f, "uid", "");
            nodesMap.putIfAbsent(fId, Map.of(
                    "id", fId,
                    "label", f.get("name") + "\n(" + f.get("code") + ")",
                    "group", "faculty",
                    "color", "#1E3A8A",
                    "font", Map.of("color", "#ffffff")
            ));

            for (Map<String, Object> m : JsonHelper.asMapList(f.get("has_major"))) {
                String mId = JsonHelper.str(m, "uid", "");
                nodesMap.putIfAbsent(mId, Map.of(
                        "id", mId,
                        "label", m.get("name") + "\n(" + m.get("code") + ")",
                        "group", "major",
                        "color", "#0284C7",
                        "font", Map.of("color", "#ffffff")
                ));
                edges.add(Map.of("from", fId, "to", mId, "label", "has_major"));

                for (Map<String, Object> gv : JsonHelper.asMapList(m.get("~belongs_to"))) {
                    String gvId = JsonHelper.str(gv, "uid", "");
                    nodesMap.putIfAbsent(gvId, Map.of(
                            "id", gvId,
                            "label", gv.get("name") + "\n(" + gv.get("code") + ")",
                            "group", "lecturer",
                            "color", "#10B981",
                            "font", Map.of("color", "#ffffff")
                    ));
                    edges.add(Map.of("from", mId, "to", gvId, "label", "belongs_to"));

                    for (Map<String, Object> sec : JsonHelper.asMapList(gv.get("~taught_by"))) {
                        Map<String, Object> sub = JsonHelper.firstMap(sec.get("of_subject"));
                        if (sub != null) {
                            String sId = JsonHelper.str(sub, "uid", "");
                            nodesMap.putIfAbsent(sId, Map.of(
                                    "id", sId,
                                    "label", sub.get("name") + "\n(" + sub.get("code") + ")",
                                    "group", "subject",
                                    "color", "#F59E0B",
                                    "font", Map.of("color", "#000000")
                            ));
                            edges.add(Map.of("from", gvId, "to", sId, "label", "teaches"));
                        }
                    }
                }
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("nodes", new ArrayList<>(nodesMap.values()));
        result.put("edges", edges);
        return result;
    }
}
