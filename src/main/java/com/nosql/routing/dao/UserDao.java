package com.nosql.routing.dao;

import com.fasterxml.jackson.databind.JsonNode;
import com.nosql.routing.db.DgraphClient;
import com.nosql.routing.security.PasswordUtil;
import com.nosql.routing.util.JsonHelper;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class UserDao {

    private final DgraphClient dgraph;

    public UserDao(DgraphClient dgraph) {
        this.dgraph = dgraph;
    }

    public Map<String, Object> getByUsername(String username) {
        String safeUsername = DgraphClient.escapeDql(username);
        String q = String.format("""
                {
                  user(func: eq(username, "%s")) @filter(type(User)) {
                    uid
                    username
                    password_hash
                    full_name
                    email
                    phone
                    role
                    must_change_password
                    is_active
                    in_faculty {
                      uid
                      code
                      name
                    }
                  }
                }
                """, safeUsername);
        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> users = JsonHelper.toMapList(data.path("user"));
        return users.isEmpty() ? null : users.get(0);
    }

    public Map<String, Object> getByUid(String uid) {
        String safeUid = DgraphClient.escapeDql(uid);
        String q = String.format("""
                {
                  user(func: uid(%s)) @filter(type(User)) {
                    uid
                    username
                    password_hash
                    full_name
                    email
                    phone
                    role
                    must_change_password
                    is_active
                    in_faculty {
                      uid
                      code
                      name
                    }
                  }
                }
                """, safeUid);
        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> users = JsonHelper.toMapList(data.path("user"));
        return users.isEmpty() ? null : users.get(0);
    }

    public void changePassword(String uid, String newPwHash) {
        Map<String, Object> mutation = new LinkedHashMap<>();
        mutation.put("uid", uid);
        mutation.put("password_hash", newPwHash);
        mutation.put("must_change_password", false);
        dgraph.mutateSet(mutation);
    }

    public void updatePhone(String uid, String phone) {
        Map<String, Object> mutation = new LinkedHashMap<>();
        mutation.put("uid", uid);
        mutation.put("phone", phone != null ? phone.trim() : "");
        dgraph.mutateSet(mutation);
    }

    public List<Map<String, Object>> getAllUsers() {
        String q = """
                {
                  users(func: type(User), orderasc: role) {
                    uid
                    username
                    full_name
                    email
                    phone
                    role
                    must_change_password
                    is_active
                    in_faculty {
                      uid
                      code
                      name
                    }
                  }
                }
                """;
        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> users = JsonHelper.toMapList(data.path("users"));

        for (Map<String, Object> u : users) {
            Map<String, Object> fac = JsonHelper.firstMap(u.get("in_faculty"));
            if (fac != null) {
                u.put("faculty_code", JsonHelper.str(fac, "code", "-"));
                u.put("faculty_name", JsonHelper.str(fac, "name", "-"));
            } else {
                u.put("faculty_code", "-");
                u.put("faculty_name", "-");
            }
            if (!u.containsKey("is_active")) {
                u.put("is_active", true);
            }
            if (!u.containsKey("must_change_password")) {
                u.put("must_change_password", false);
            }
        }
        return users;
    }

    public void toggleActive(String uid, boolean currentState) {
        Map<String, Object> mutation = new LinkedHashMap<>();
        mutation.put("uid", uid);
        mutation.put("is_active", !currentState);
        dgraph.mutateSet(mutation);
    }

    public void resetPassword(String uid, String defaultPassword) {
        String pwHash = PasswordUtil.hashPassword(defaultPassword);
        Map<String, Object> mutation = new LinkedHashMap<>();
        mutation.put("uid", uid);
        mutation.put("password_hash", pwHash);
        mutation.put("must_change_password", true);
        dgraph.mutateSet(mutation);
    }

    public Map<String, Object> getStudentRelations(String username) {
        String safeUsername = DgraphClient.escapeDql(username);
        String q = String.format("""
                {
                  student(func: eq(username, "%s")) @filter(type(User)) {
                    uid
                    in_faculty {
                      uid
                      code
                    }
                    enrolled_in {
                      code
                      taught_by {
                        uid
                        code
                      }
                    }
                  }
                }
                """, safeUsername);
        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> students = JsonHelper.toMapList(data.path("student"));
        if (students.isEmpty()) {
            Map<String, Object> empty = new HashMap<>();
            empty.put("faculty_uid", null);
            empty.put("enrolled_lecturer_uids", new HashSet<String>());
            return empty;
        }

        Map<String, Object> st = students.get(0);
        Map<String, Object> fac = JsonHelper.firstMap(st.get("in_faculty"));
        String facUid = fac != null ? JsonHelper.str(fac, "uid", null) : null;

        Set<String> lecturerUids = new HashSet<>();
        for (Map<String, Object> sec : JsonHelper.asMapList(st.get("enrolled_in"))) {
            for (Map<String, Object> gv : JsonHelper.asMapList(sec.get("taught_by"))) {
                String gvUid = JsonHelper.str(gv, "uid", null);
                if (gvUid != null) {
                    lecturerUids.add(gvUid);
                }
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("student_uid", st.get("uid"));
        result.put("faculty_uid", facUid);
        result.put("enrolled_lecturer_uids", lecturerUids);
        return result;
    }

    public Map<String, Object> getStudentFullProfile(String username) {
        String safeUsername = DgraphClient.escapeDql(username);
        String q = String.format("""
                {
                  student(func: eq(username, "%s")) @filter(type(User)) {
                    uid
                    username
                    full_name
                    email
                    phone
                    role
                    in_faculty {
                      uid
                      code
                      name
                    }
                    enrolled_in {
                      uid
                      code
                      room
                      semester
                      of_subject {
                        code
                        name
                        credits
                      }
                      taught_by {
                        uid
                        code
                        name
                        title
                        email
                      }
                    }
                  }
                }
                """, safeUsername);
        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> students = JsonHelper.toMapList(data.path("student"));
        if (students.isEmpty()) {
            return null;
        }

        Map<String, Object> st = students.get(0);
        Map<String, Object> fac = JsonHelper.firstMap(st.get("in_faculty"));
        if (fac != null) {
            st.put("faculty_code", JsonHelper.str(fac, "code", "-"));
            st.put("faculty_name", JsonHelper.str(fac, "name", "-"));
        } else {
            st.put("faculty_code", "-");
            st.put("faculty_name", "-");
        }

        // Chuẩn hóa taught_by và of_subject cho Thymeleaf
        List<Map<String, Object>> enrolled = JsonHelper.asMapList(st.get("enrolled_in"));
        for (Map<String, Object> sec : enrolled) {
            sec.put("taught_by_single", JsonHelper.firstMap(sec.get("taught_by")));
            sec.put("of_subject_single", JsonHelper.firstMap(sec.get("of_subject")));
        }
        st.put("enrolled_in", enrolled);
        return st;
    }
}
