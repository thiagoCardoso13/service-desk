package com.thiago.servicedesk;

public record User(long id, String username, String displayName, Role role) {
    public enum Role { REQUESTER, AGENT, MANAGER }

    boolean isStaff() {
        return role != Role.REQUESTER;
    }
}
