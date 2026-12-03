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
public class ChatDao {

    private final DgraphClient dgraph;
    private final UserDao userDao;
    private final LecturerDao lecturerDao;

    public ChatDao(DgraphClient dgraph, UserDao userDao, LecturerDao lecturerDao) {
        this.dgraph = dgraph;
        this.userDao = userDao;
        this.lecturerDao = lecturerDao;
    }

    public String sendMessage(String senderUid, String receiverUid, String content) {
        if (content == null || content.isBlank()) {
            return null;
        }
        String nowStr = ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'"));
        Map<String, Object> mutation = new LinkedHashMap<>();
        mutation.put("uid", "_:new_msg");
        mutation.put("dgraph.type", "Message");
        mutation.put("message_text", content.trim());
        mutation.put("sent_at", nowStr);
        mutation.put("sender", Map.of("uid", senderUid));
        mutation.put("receiver", Map.of("uid", receiverUid));

        JsonNode res = dgraph.mutateSet(mutation);
        return res.path("uids").path("new_msg").asText(null);
    }

    public List<Map<String, Object>> getConversation(String user1Uid, String user2Uid, int limit) {
        String u1 = DgraphClient.escapeDql(user1Uid);
        String u2 = DgraphClient.escapeDql(user2Uid);
        String q = String.format("""
                {
                  sent(func: type(Message), orderasc: sent_at) @filter(uid_in(sender, %s) AND uid_in(receiver, %s)) {
                    uid
                    message_text
                    sent_at
                    sender {
                      uid
                      username
                      full_name
                    }
                    receiver {
                      uid
                      username
                      full_name
                    }
                  }

                  received(func: type(Message), orderasc: sent_at) @filter(uid_in(sender, %s) AND uid_in(receiver, %s)) {
                    uid
                    message_text
                    sent_at
                    sender {
                      uid
                      username
                      full_name
                    }
                    receiver {
                      uid
                      username
                      full_name
                    }
                  }
                }
                """, u1, u2, u2, u1);

        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> allMsgs = new ArrayList<>();
        allMsgs.addAll(JsonHelper.toMapList(data.path("sent")));
        allMsgs.addAll(JsonHelper.toMapList(data.path("received")));

        allMsgs.sort(Comparator.comparing(m -> JsonHelper.str(m, "sent_at", "")));

        List<Map<String, Object>> normalized = new ArrayList<>();
        for (Map<String, Object> m : allMsgs) {
            Map<String, Object> senderObj = JsonHelper.firstMap(m.get("sender"));
            String sUid = JsonHelper.str(senderObj, "uid", null);
            String sName = JsonHelper.str(senderObj, "full_name", "");

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("uid", m.get("uid"));
            item.put("text", m.get("message_text"));
            item.put("sent_at", m.get("sent_at"));
            item.put("sender_uid", sUid);
            item.put("sender_name", sName);
            item.put("is_mine", Objects.equals(sUid, user1Uid));
            normalized.add(item);
        }

        if (normalized.size() > limit) {
            return normalized.subList(normalized.size() - limit, normalized.size());
        }
        return normalized;
    }

    public List<Map<String, Object>> getActiveConversations(String currentUserUid) {
        String uUid = DgraphClient.escapeDql(currentUserUid);
        String q = String.format("""
                {
                  sent(func: type(Message)) @filter(uid_in(sender, %s)) {
                    receiver { uid }
                    sent_at
                    message_text
                  }

                  received(func: type(Message)) @filter(uid_in(receiver, %s)) {
                    sender { uid }
                    sent_at
                    message_text
                  }
                }
                """, uUid, uUid);

        JsonNode data = dgraph.query(q);
        Set<String> partnerUids = new LinkedHashSet<>();
        Map<String, Map<String, String>> lastMessages = new HashMap<>();

        for (Map<String, Object> m : JsonHelper.toMapList(data.path("sent"))) {
            Map<String, Object> rec = JsonHelper.firstMap(m.get("receiver"));
            String rUid = JsonHelper.str(rec, "uid", null);
            String sentAt = JsonHelper.str(m, "sent_at", "");
            if (rUid != null && !rUid.equals(currentUserUid)) {
                partnerUids.add(rUid);
                if (!lastMessages.containsKey(rUid) || sentAt.compareTo(lastMessages.get(rUid).get("sent_at")) > 0) {
                    lastMessages.put(rUid, Map.of(
                            "text", JsonHelper.str(m, "message_text", ""),
                            "sent_at", sentAt
                    ));
                }
            }
        }

        for (Map<String, Object> m : JsonHelper.toMapList(data.path("received"))) {
            Map<String, Object> snd = JsonHelper.firstMap(m.get("sender"));
            String sUid = JsonHelper.str(snd, "uid", null);
            String sentAt = JsonHelper.str(m, "sent_at", "");
            if (sUid != null && !sUid.equals(currentUserUid)) {
                partnerUids.add(sUid);
                if (!lastMessages.containsKey(sUid) || sentAt.compareTo(lastMessages.get(sUid).get("sent_at")) > 0) {
                    lastMessages.put(sUid, Map.of(
                            "text", JsonHelper.str(m, "message_text", ""),
                            "sent_at", sentAt
                    ));
                }
            }
        }

        List<Map<String, Object>> contacts = new ArrayList<>();
        for (String pUid : partnerUids) {
            Map<String, Object> u = userDao.getByUid(pUid);
            if (u != null) {
                String role = JsonHelper.str(u, "role", "");
                String roleVn = switch (role) {
                    case "admin" -> "Quản Trị Viên";
                    case "staff" -> "Cán Bộ Khoa (Trưởng Khoa)";
                    case "lecturer" -> "Giảng Viên";
                    case "student" -> "Sinh Viên";
                    default -> role.isEmpty() ? "Người dùng" : role;
                };
                Map<String, String> last = lastMessages.getOrDefault(pUid, Map.of("text", "", "sent_at", ""));
                Map<String, Object> contact = new LinkedHashMap<>();
                contact.put("uid", u.get("uid"));
                contact.put("name", u.get("full_name"));
                contact.put("sub_info", roleVn + " • @" + u.get("username"));
                contact.put("email", JsonHelper.str(u, "email", ""));
                contact.put("role", role);
                contact.put("last_message", last.get("text"));
                contact.put("last_time", last.get("sent_at"));
                contacts.add(contact);
            } else {
                Map<String, Object> gv = lecturerDao.getByUid(pUid);
                if (gv != null) {
                    Map<String, String> last = lastMessages.getOrDefault(pUid, Map.of("text", "", "sent_at", ""));
                    Map<String, Object> contact = new LinkedHashMap<>();
                    contact.put("uid", gv.get("uid"));
                    contact.put("name", gv.get("name"));
                    contact.put("sub_info", JsonHelper.str(gv, "title", "Giảng viên") + " • " + gv.get("code"));
                    contact.put("email", JsonHelper.str(gv, "email", ""));
                    contact.put("role", "lecturer");
                    contact.put("last_message", last.get("text"));
                    contact.put("last_time", last.get("sent_at"));
                    contacts.add(contact);
                }
            }
        }

        contacts.sort((a, b) -> JsonHelper.str(b, "last_time", "").compareTo(JsonHelper.str(a, "last_time", "")));
        return contacts;
    }

    public Map<String, Object> getSupportContacts(String currentUserFacultyCode) {
        String q = """
                {
                  admins(func: eq(role, "admin")) @filter(type(User)) {
                    uid
                    username
                    full_name
                    email
                    role
                  }
                  staffs(func: eq(role, "staff")) @filter(type(User)) {
                    uid
                    username
                    full_name
                    email
                    role
                    in_faculty {
                      code
                      name
                    }
                  }
                }
                """;
        JsonNode data = dgraph.query(q);
        List<Map<String, Object>> admins = JsonHelper.toMapList(data.path("admins"));
        List<Map<String, Object>> staffs = JsonHelper.toMapList(data.path("staffs"));

        Map<String, Object> adminUser = admins.isEmpty() ? null : admins.get(0);
        Map<String, Object> matchedStaff = null;

        if (currentUserFacultyCode != null && !currentUserFacultyCode.isBlank()) {
            for (Map<String, Object> s : staffs) {
                Map<String, Object> fac = JsonHelper.firstMap(s.get("in_faculty"));
                String fCode = JsonHelper.str(fac, "code", "");
                if (currentUserFacultyCode.equals(fCode)) {
                    matchedStaff = s;
                    break;
                }
            }
        }
        if (matchedStaff == null && !staffs.isEmpty()) {
            matchedStaff = staffs.get(0);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("admin", adminUser);
        result.put("staff", matchedStaff);
        return result;
    }
}
