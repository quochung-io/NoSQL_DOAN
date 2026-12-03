package com.nosql.routing.security;

import java.io.Serializable;

public class FlashMessage implements Serializable {
    private String category;
    private String message;

    public FlashMessage() {
    }

    public FlashMessage(String category, String message) {
        this.category = category;
        this.message = message;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
