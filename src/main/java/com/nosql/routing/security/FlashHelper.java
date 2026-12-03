package com.nosql.routing.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.ui.Model;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.FlashMapManager;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Hỗ trợ hiển thị thông báo Flash (success, danger, warning, info) giống Flask.
 */
public final class FlashHelper {

    public static final String FLASH_KEY = "flashMessages";

    private FlashHelper() {
    }

    @SuppressWarnings("unchecked")
    public static void add(RedirectAttributes redirectAttributes, String category, String message) {
        Object existing = redirectAttributes.getFlashAttributes().get(FLASH_KEY);
        List<FlashMessage> list;
        if (existing instanceof List<?> existingList) {
            list = new ArrayList<>((List<FlashMessage>) existingList);
        } else {
            list = new ArrayList<>();
        }
        list.add(new FlashMessage(category, message));
        redirectAttributes.addFlashAttribute(FLASH_KEY, list);
    }

    @SuppressWarnings("unchecked")
    public static void add(Model model, String category, String message) {
        Object existing = model.asMap().get(FLASH_KEY);
        List<FlashMessage> list;
        if (existing instanceof List<?> existingList) {
            list = new ArrayList<>((List<FlashMessage>) existingList);
        } else {
            list = new ArrayList<>();
        }
        list.add(new FlashMessage(category, message));
        model.addAttribute(FLASH_KEY, list);
    }

    @SuppressWarnings("unchecked")
    public static void addForRedirect(HttpServletRequest request, HttpServletResponse response, String category, String message) {
        FlashMap flashMap = RequestContextUtils.getOutputFlashMap(request);
        Object existing = flashMap.get(FLASH_KEY);
        List<FlashMessage> list;
        if (existing instanceof List<?> existingList) {
            list = new ArrayList<>((List<FlashMessage>) existingList);
        } else {
            list = new ArrayList<>();
        }
        list.add(new FlashMessage(category, message));
        flashMap.put(FLASH_KEY, list);

        FlashMapManager manager = RequestContextUtils.getFlashMapManager(request);
        if (manager != null) {
            manager.saveOutputFlashMap(flashMap, request, response);
        }
    }
}
