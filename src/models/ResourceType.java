package models;

import java.io.Serializable;

public enum ResourceType implements Serializable {
	FILE, USER_INPUT, USER_OUTPUT;
	
	public static ResourceType parseResource(String s) {
        if (s == null) {
            throw new IllegalArgumentException("Resource name cannot be null");
        }
        switch (s.trim().toLowerCase()) {
            case "file":
                return FILE;
            case "userinput":
                return USER_INPUT;
            case "useroutput":
                return USER_OUTPUT;
            default:
                throw new IllegalArgumentException("Unknown resource: " + s);
        }
    }
}
