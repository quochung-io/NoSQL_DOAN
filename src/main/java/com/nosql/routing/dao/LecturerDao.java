package com.nosql.routing.dao;

import com.fasterxml.jackson.databind.JsonNode;
import com.nosql.routing.db.DgraphClient;
import com.nosql.routing.util.JsonHelper;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class LecturerDao {

    private final DgraphClient dgraph;

    public LecturerDao(DgraphClient dgraph) {
        this.dgraph = dgraph;
    }

    public List<Map<String, Object>> searchLecturers(String keyword, String facultyCode, String majorCode, String subjectCode) {
        String filterClause = "type(Lecturer)";
        if (keyword != null && !keyword.isBlank()) {
            String safeKw = DgraphClient.escapeDql(keyword.trim());
            filterClause = "anyofterms(name, \"" + safeKw + "\")";
        }

        String q = String.format("""
                {
                  lecturers(func: type(Lecturer)) @filter(%s) {
                    uid
                    code
                    name
                    email
                    title
                    is_head
                    belongs_to {
                      uid
                      code
                      name
                      ~has_major {
                        uid
                        code
                        name
                      }
                    }
                    ~taught_by {
                      code
                      of_subject {
                        code
                        name
                      }
                    }
                  }
                }
                """, filterClause);

        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> lecturers = JsonHelper.toMapList(data.path("lecturers"));
        List<Map<String, Object>> filtered = new ArrayList<>();

        for (Map<String, Object> gv : lecturers) {
            Map<String, Object> major = JsonHelper.firstMap(gv.get("belongs_to"));
            if (major == null) major = new HashMap<>();
            Map<String, Object> fac = JsonHelper.firstMap(major.get("~has_major"));
            if (fac == null) fac = new HashMap<>();

            if (facultyCode != null && !facultyCode.isBlank() && !facultyCode.equals(fac.get("code"))) {
                continue;
            }
            if (majorCode != null && !majorCode.isBlank() && !majorCode.equals(major.get("code"))) {
                continue;
            }
            if (subjectCode != null && !subjectCode.isBlank()) {
                boolean teachesSubject = false;
                for (Map<String, Object> sec : JsonHelper.asMapList(gv.get("~taught_by"))) {
                    Map<String, Object> sub = JsonHelper.firstMap(sec.get("of_subject"));
                    if (sub != null && subjectCode.equals(sub.get("code"))) {
                        teachesSubject = true;
                        break;
                    }
                }
                if (!teachesSubject) {
                    continue;
                }
            }

            gv.put("faculty", fac);
            gv.put("major", major);
            filtered.add(gv);
        }

        return filtered;
    }

    public List<Map<String, Object>> searchLecturers() {
        return searchLecturers("", "", "", "");
    }

    public Map<String, Object> getByUid(String uid) {
        String safeUid = DgraphClient.escapeDql(uid);
        String q = String.format("""
                {
                  lecturer(func: uid(%s)) @filter(type(Lecturer)) {
                    uid
                    code
                    name
                    email
                    title
                    is_head
                    belongs_to {
                      uid
                      code
                      name
                      ~has_major {
                        uid
                        code
                        name
                      }
                    }
                    has_channel {
                      uid
                      channel_type
                      channel_value
                      visibility
                      active_days
                      start_time
                      end_time
                    }
                    escalates_to {
                      uid
                      name
                      title
                      email
                      phone
                      location
                    }
                    ~taught_by {
                      uid
                      code
                      room
                      semester
                      of_subject {
                        code
                        name
                        credits
                      }
                    }
                  }
                }
                """, safeUid);

        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> list = JsonHelper.toMapList(data.path("lecturer"));
        if (list.isEmpty()) return null;

        Map<String, Object> gv = list.get(0);
        Map<String, Object> major = JsonHelper.firstMap(gv.get("belongs_to"));
        if (major != null) {
            gv.put("belongs_to", major);
        }
        List<Map<String, Object>> sections = JsonHelper.asMapList(gv.get("~taught_by"));
        for (Map<String, Object> sec : sections) {
            sec.put("of_subject", JsonHelper.firstMap(sec.get("of_subject")));
        }
        gv.put("taught_sections", sections);
        return gv;
    }

    public Map<String, Object> getByEmail(String email) {
        String safeEmail = DgraphClient.escapeDql(email);
        String q = String.format("""
                {
                  lecturer(func: eq(email, "%s")) @filter(type(Lecturer)) {
                    uid
                    code
                    name
                    email
                    title
                    is_head
                    belongs_to {
                      code
                      name
                    }
                    escalates_to {
                      uid
                      name
                      title
                    }
                    has_channel {
                      uid
                      channel_type
                      channel_value
                      visibility
                      active_days
                      start_time
                      end_time
                    }
                  }
                }
                """, safeEmail);

        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> list = JsonHelper.toMapList(data.path("lecturer"));
        if (list.isEmpty()) return null;

        Map<String, Object> gv = list.get(0);
        gv.put("escalates_to_single", JsonHelper.firstMap(gv.get("escalates_to")));
        return gv;
    }

    public void updateEscalation(String lecturerUid, String targetUid) {
        Map<String, Object> mutation = new LinkedHashMap<>();
        mutation.put("uid", lecturerUid);
        mutation.put("escalates_to", Map.of("uid", targetUid));
        dgraph.mutateSet(mutation);
    }

    public void updateChannel(String channelUid, Map<String, Object> updates) {
        Map<String, Object> mutation = new LinkedHashMap<>();
        mutation.put("uid", channelUid);
        mutation.put("dgraph.type", "Channel");
        mutation.putAll(updates);
        dgraph.mutateSet(mutation);
    }

    public void addChannel(String lecturerUid, Map<String, Object> channelData) {
        String cUid = "_:new_channel";
        Map<String, Object> cNode = new LinkedHashMap<>();
        cNode.put("uid", cUid);
        cNode.put("dgraph.type", "Channel");
        cNode.putAll(channelData);

        Map<String, Object> link = new LinkedHashMap<>();
        link.put("uid", lecturerUid);
        link.put("has_channel", List.of(Map.of("uid", cUid)));

        dgraph.mutateSet(List.of(cNode, link));
    }

    public void deleteChannel(String channelUid) {
        dgraph.mutateDelete(Map.of("uid", channelUid));
    }

    public List<Map<String, Object>> getAllFacultiesAndMajors() {
        String q = """
                {
                  faculties(func: type(Faculty)) {
                    uid
                    code
                    name
                    has_office {
                      uid
                      name
                      location
                      phone
                      email
                    }
                    has_major {
                      uid
                      code
                      name
                    }
                  }
                }
                """;
        JsonNode data = dgraph.query(q);
        return JsonHelper.toMapList(data.path("faculties"));
    }

    public List<Map<String, Object>> getAllSubjects() {
        String q = """
                {
                  subjects(func: type(Subject), orderasc: code) {
                    uid
                    code
                    name
                    credits
                  }
                }
                """;
        JsonNode data = dgraph.query(q);
        return JsonHelper.toMapList(data.path("subjects"));
    }
}
