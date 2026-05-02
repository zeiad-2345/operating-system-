package viewModels;

import java.io.Serializable;

public class MemoryRow implements Serializable {
    private final String address;
    private final String key;
    private final String value;
    private final String processId;
    private final String type;

    public MemoryRow(String address, String key, String value, String processId, String type) {
        this.address = address;
        this.key = key;
        this.value = value;
        this.processId = processId;
        this.type = type;
    }

    public String getAddress() {
        return address;
    }

    public String getKey() {
        return key;
    }

    public String getValue() {
        return value;
    }

    public String getProcessId() {
        return processId;
    }

    public String getType() {
        return type;
    }
}