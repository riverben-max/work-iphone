package org.xxg.backend.backend.dto;

import java.util.List;

public class ImportPhoneRequest {
    private List<Item> items;
    private String text;

    public List<Item> getItems() { return items; }
    public void setItems(List<Item> items) { this.items = items; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }

    public static class Item {
        private String phone;
        private String keyword;
        private String notes;

        public String getPhone() { return phone; }
        public void setPhone(String phone) {
            this.phone = phone == null ? null : phone.trim();
        }
        public String getKeyword() { return keyword; }
        public void setKeyword(String keyword) {
            this.keyword = keyword == null ? null : keyword.trim();
        }
        public String getNotes() { return notes; }
        public void setNotes(String notes) {
            this.notes = notes == null ? null : notes.trim();
        }
    }
}
