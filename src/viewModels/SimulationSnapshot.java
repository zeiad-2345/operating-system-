package viewModels;

import java.util.ArrayList;
import java.util.List;

public class SimulationSnapshot {
	public int clock;
    public String algorithm;
    public int quantum;
    public boolean running;
    public boolean finished;

    public String currentProcessId;
    public String currentProcessState;
    public int currentProgramCounter;
    public String currentInstruction;

    public ArrayList<String> eventLog;

    public ArrayList<QueueProcessView> readyQueue;
    public ArrayList<QueueProcessView> blockedQueue;
    public ArrayList<QueueProcessView> finishedQueue;
    
    public ArrayList<MemoryRow> memoryRows;
    public ArrayList<PcbRow> pcbRows;
    
    public boolean fileLocked;
    public String fileOwner;
    public List<String> fileWaitQueue;
    
    public boolean userInputLocked;
    public String userInputOwner;
    public List<String> userInputWaitQueue;
    
    public boolean userOutputLocked;
    public String userOutputOwner;
    public List<String> userOutputWaitQueue;
    
    public List<String> onDiskProcesses;
    public String lastSwapEvent;
}
