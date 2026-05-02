package models;

import java.io.Serializable;

public class MemoryWord implements Serializable {
	private String key;
    private Object value;
    private int ownerProcessId;
    private MemoryWordType type;

    public MemoryWord(String key, Object value, int ownerProcessId, MemoryWordType type) {
        this.key = key;
        this.value = value;
        this.ownerProcessId = ownerProcessId;
        this.type = type;
    }

    public String getKey() { return key; }
    public Object getValue() { return value; }
    public int getOwnerProcessId() { return ownerProcessId; }
    public MemoryWordType getType() { return type; }

    public void setKey(String key) { this.key = key; }
    public void setValue(Object value) { this.value = value; }
    public void setOwnerProcessId(int ownerProcessId) { this.ownerProcessId = ownerProcessId; }
    public void setType(MemoryWordType type) { this.type = type; }
    @Override
    public String toString() {
        // This format: key;value;ownerID;type
        return key + ";" + value + ";" + ownerProcessId + ";" + type;
    }
}
