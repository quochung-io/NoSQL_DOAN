package com.nosql.routing;

import com.nosql.routing.security.PasswordUtil;
import com.nosql.routing.service.VisibilityService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.*;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CampusRoutingApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private VisibilityService visibilityService;

    @Test
    void loginPageRendersHtml() throws Exception {
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("CampusRouting")))
                .andExpect(content().string(containsString("Cổng Thông Tin Liên Lạc")));
    }

    @Test
    void unauthenticatedRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/student/search"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void bcryptCompatibilityAndVisibilityRules() {
        String hash = PasswordUtil.hashPassword("Sv@123");
        assertTrue(PasswordUtil.checkPassword("Sv@123", hash));
        assertFalse(PasswordUtil.checkPassword("wrong", hash));

        List<Map<String, Object>> channels = List.of(
                Map.of("channel_type", "email", "channel_value", "a@b.vn", "visibility", "all_students"),
                Map.of("channel_type", "zalo", "channel_value", "0910000001", "visibility", "same_faculty"),
                Map.of("channel_type", "phone", "channel_value", "0980000001", "visibility", "enrolled_only"),
                Map.of("channel_type", "teams", "channel_value", "secret", "visibility", "hidden")
        );

        Map<String, Object> relations = Map.of(
                "faculty_uid", "0x1",
                "enrolled_lecturer_uids", Set.of("0x20")
        );

        List<Map<String, Object>> filtered = visibilityService.filterChannels(channels, relations, "0x1", "0x99", "student");
        assertEquals(3, filtered.size()); // hidden bị loại bỏ
        assertEquals(true, filtered.get(0).get("accessible")); // all_students
        assertEquals(true, filtered.get(1).get("accessible")); // same_faculty
        assertEquals(false, filtered.get(2).get("accessible")); // enrolled_only bị khóa
        assertEquals("****** (Bị giới hạn)", filtered.get(2).get("channel_value"));
    }
}
