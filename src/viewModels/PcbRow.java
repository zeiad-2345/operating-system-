package viewModels;

import java.io.Serializable;

public class PcbRow implements Serializable {
    private final String processId;
    private final String state;
    private final int programCounter;
    private final String inMemory;
    private final String arrival;

    public PcbRow(String processId, String state, int programCounter, String inMemory, String arrival) {
        this.processId = processId;
        this.state = state;
        this.programCounter = programCounter;
        this.inMemory = inMemory;
        this.arrival = arrival;
    }

    public String getProcessId() {
        return processId;
    }

    public String getState() {
        return state;
    }

    public int getProgramCounter() {
        return programCounter;
    }

    public String getInMemory() {
        return inMemory;
    }
    
    public String getArrival() {
    	return arrival;
    }
}
