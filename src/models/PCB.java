package models;

import java.io.Serializable;

public class PCB implements Serializable {
	
	private int processId;
	private ProcessState state;
	private int programCounter;
	private MemoryBounds memoryBounds;
	
	public PCB(int processID, ProcessState processState, int programCounter, MemoryBounds memoryBounds) {
		super();
		this.processId = processID;
		this.state = processState;
		this.programCounter = programCounter;
		this.memoryBounds = memoryBounds;
	}
	
	public int getProcessId() { return processId; }
    public ProcessState getState() { return state; }
    public int getProgramCounter() { return programCounter; }
    public MemoryBounds getMemoryBounds() { return memoryBounds; }

    public void setState(ProcessState state) { this.state = state; }
    public void setProgramCounter(int programCounter) { this.programCounter = programCounter; }
    public void setMemoryBounds(MemoryBounds memoryBounds) { this.memoryBounds = memoryBounds; }
}
