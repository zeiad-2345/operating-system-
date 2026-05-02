package memory;

import models.*;
import models.Process;
import viewModels.MemoryRow;

import java.io.*;
import java.util.ArrayList;
import java.util.function.Consumer;

public class Memory {

    private Object[] ram;
    private static final int HEADER_SIZE = 7;
    private ArrayList<Process> onDiskProcesses;
    private Consumer<String> eventLogger; 

    public Memory() {
        this.ram = new Object[40];
        this.onDiskProcesses = new ArrayList<Process>();
        this.eventLogger = null;
    }
    
    public void setEventLogger(Consumer<String> eventLogger) {
        this.eventLogger = eventLogger;
    }

    private void logEvent(String message) {
        if (eventLogger != null) {
            eventLogger.accept(message);
        } else {
            System.out.println(message);
        }
    }

    public boolean allocateProcess(Process process) {
        // 1. Check if this process is already "on disk" (was swapped out)
        String fileName = getSwapFileName(process.getProcessId());
        File swapFile = new File(fileName);

        if (swapFile.exists()) {
        	logEvent("Process " + process.getProcessId() + " found on disk. Attempting swap-in...");
            return swapIn(process);
        }

        ArrayList<Instruction> instructions = process.getInstructions();
        int totalSize = HEADER_SIZE + instructions.size();
        int base = findStartingIndex(totalSize);

        if (base != -1) {
            // Update Process and PCB metadata
            MemoryBounds bounds = new MemoryBounds(base, base + totalSize - 1);
            process.getPcb().setProgramCounter(base + 7);
            process.getPcb().setMemoryBounds(bounds);
            process.getPcb().setState(ProcessState.READY);
            process.setInMemory(true);

            int pid = process.getProcessId();

            // 2. Store PCB Header as MemoryWords (Type: PCB)
            ram[base + 0] = new MemoryWord("ID", pid, pid, MemoryWordType.PCB);
            ram[base + 1] = new MemoryWord("STATE", ProcessState.READY, pid, MemoryWordType.PCB);
            ram[base + 2] = new MemoryWord("PC", base + 7, pid, MemoryWordType.PCB);
            ram[base + 3] = new MemoryWord("BOUNDS", bounds, pid, MemoryWordType.PCB);

            // 3. Initialize Variable slots as null (or Empty MemoryWords)
            // Note: It is safer to leave them null until writeVariable is called
            ram[base + 4] = null;
            ram[base + 5] = null;
            ram[base + 6] = null;

            // 4. Store Instructions as MemoryWords (Type: INSTRUCTION)
            for (int i = 0; i < instructions.size(); i++) {
                // We store the instruction string/object inside the MemoryWord value
                ram[base + 7 + i] = new MemoryWord("INSTR", instructions.get(i), pid, MemoryWordType.INSTRUCTION);
            }

            logEvent("[Memory] Process " + pid + " allocated at index: " + base);
            return true;
        } else {
        	logEvent("[Memory] Memory Full! Cannot allocate Process " + process.getProcessId());
            return false;
        }
    }

    public void deallocateProcess(Process process) {
        int[] bounds = getProcessBounds(process);
        if (bounds != null) {
            for (int i = bounds[0]; i <= bounds[1]; i++) {
                ram[i] = null;
            }
            process.setInMemory(false);
            process.getPcb().setState(ProcessState.TERMINATED);
            process.setFinished(true);
            logEvent("[Memory] Process " + process.getProcessId() + " cleared from RAM.");
        }
    }

    public int findStartingIndex(int sizeNeeded) { // assuming that scheduler or interpreter will read the .txt file , and send the size needed whivh is instructions +7
        int count = 0;
        for (int i = 0; i < ram.length; i++) {
            if (ram[i] == null) {
                count++;
                if (count == sizeNeeded)
                    return i - sizeNeeded + 1;
            } else {
                count = 0;
            }
        }
        return -1;
    }

    private int findBaseAddress(Process process) {
        int targetId = process.getProcessId();
        for (int i = 0; i < ram.length; i++) {
            if (ram[i] instanceof MemoryWord) {
                MemoryWord word = (MemoryWord) ram[i];
                if (word.getType() == MemoryWordType.PCB &&
                        word.getKey().equals("ID") &&
                        (int) word.getValue() == targetId) {
                    return i;
                }
            }
        }
        return -1;
    }

    public int[] getProcessBounds(Process process) {
        int base = findBaseAddress(process);
        if (base != -1) {
            MemoryWord word = (MemoryWord) ram[base + 3];
            MemoryBounds mb = (MemoryBounds) word.getValue();
            return new int[] { mb.getLowerBound(), mb.getUpperBound() };
        }
        return null;
    }

    public void updateProgramCounter(Process process, int newPc) {
        int base = findBaseAddress(process);
        if (base != -1) {
            // Wrap the new PC in a MemoryWord
            ram[base + 2] = new MemoryWord("PC", newPc, process.getProcessId(), MemoryWordType.PCB);
            process.getPcb().setProgramCounter(newPc);
        }
    }

    public void updateProcessState(Process process, ProcessState newState) {
        int base = findBaseAddress(process);
        if (base != -1) {
            MemoryWord stateWord = (MemoryWord) ram[base + 1];
            stateWord.setValue(newState);
            process.getPcb().setState(newState);
        }
    }

    public void writeVariable(Process process, String variableName, Object value) {
        int base = findBaseAddress(process);
        if (base == -1)
            return;

        for (int i = 4; i <= 6; i++) {
            MemoryWord word = (MemoryWord) ram[base + i]; // Cast to MemoryWord
            if (word != null) {
                if (word.getKey().equals(variableName)) {
                    word.setValue(value);
                    return;
                }
            }
        }

        // If not found, create a new MemoryWord wrapping a Variable
        for (int i = 4; i <= 6; i++) {
            if (ram[base + i] == null) {
                ram[base + i] = new MemoryWord(variableName, value, process.getProcessId(), MemoryWordType.VARIABLE);
                return;
            }
        }
    }

    public Object readVariable(Process process, String variableName) {
        int base = findBaseAddress(process);
        if (base != -1) {
            for (int i = 4; i <= 6; i++) {
                if (ram[base + i] instanceof MemoryWord) {
                    MemoryWord word = (MemoryWord) ram[base + i];
                    if (word.getType() == MemoryWordType.VARIABLE) {
                        if (word.getKey().equals(variableName)) {
                            return word.getValue();
                        }
                    }
                }
            }
        }
        return null;
    }

    public boolean swapOut(Process process) {
        int[] bounds = getProcessBounds(process);
        if (bounds == null) {
        	logEvent("[Memory] Cannot swap out Process " + process.getProcessId() + ": bounds not found.");
            return false;
        }

        MemoryWord[] segment = extractProcessSegment(process); // returns a list of memory words that belong to this process
        if (segment == null) {
        	logEvent("[Memory] Cannot swap out Process " + process.getProcessId() + ": segment is null.");
            return false;
        }
        String fileName = getSwapFileName(process.getProcessId());

        // Writing the serialized object list to the file
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(fileName))) {
            oos.writeObject(segment);
        } catch (IOException e) {
        	logEvent("[Memory] Critical Error: Swap Out failed for Process " + process.getProcessId());
            return false;
        }

        // Clearing ram
        for (int i = bounds[0]; i <= bounds[1]; i++) {
            ram[i] = null;
        }
        process.setInMemory(false);
        if (!onDiskProcesses.contains(process)) {
            onDiskProcesses.add(process);
        }

        logEvent("[Memory] Process " + process.getProcessId() + " swapped out to " + fileName);
        logEvent("[Memory] Disk format for P" + process.getProcessId() + ": " + formatDiskSegment(segment));
        return true;
    }

    public boolean swapIn(Process process) {
        String fileName = getSwapFileName(process.getProcessId());
        File file = new File(fileName);

        if (!file.exists()) {
        	logEvent("[Memory] Error: Swap file not found for Process " + process.getProcessId());
            return false;
        }

        MemoryWord[] segment;

        try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(file))) {
            segment = (MemoryWord[]) ois.readObject();
        } catch (IOException | ClassNotFoundException e) {
        	logEvent("[Memory] Critical Error during Swap In for Process " + process.getProcessId());
            return false;
        }

        int sizeNeeded = segment.length;
        int newBase = findStartingIndex(sizeNeeded);

        if (newBase == -1) {
        	logEvent("[Memory] No space in RAM to swap process " + process.getProcessId() + " back in!");
            return false;
        }

        // Reading old metadata before modification
        MemoryWord oldPcWord = segment[2];
        MemoryWord oldBoundsWord = segment[3];

        int oldPc = (int) oldPcWord.getValue();
        MemoryBounds oldBounds = (MemoryBounds) oldBoundsWord.getValue();
        int oldBase = oldBounds.getLowerBound();

        int instructionOffset = oldPc - (oldBase + HEADER_SIZE);
        int newPc = newBase + HEADER_SIZE + instructionOffset;
        MemoryBounds newBounds = new MemoryBounds(newBase, newBase + sizeNeeded - 1);

        for (int i = 0; i < sizeNeeded; i++) {
            MemoryWord word = segment[i];

            if (word == null) {
                ram[newBase + i] = null;
                continue;
            }

            MemoryWord relocatedWord = word;

            if (i == 1) { // STATE
                relocatedWord = new MemoryWord("STATE", ProcessState.READY, process.getProcessId(), MemoryWordType.PCB);
            } else if (i == 2) { // PC
                relocatedWord = new MemoryWord("PC", newPc, process.getProcessId(), MemoryWordType.PCB);
            } else if (i == 3) { // BOUNDS
                relocatedWord = new MemoryWord("BOUNDS", newBounds, process.getProcessId(), MemoryWordType.PCB);
            }

            ram[newBase + i] = relocatedWord;
        }

        // Updating Process PCB
        process.getPcb().setMemoryBounds(newBounds);
        process.getPcb().setProgramCounter(newPc);
        process.getPcb().setState(ProcessState.READY);
        process.setInMemory(true);
        onDiskProcesses.remove(process);

        if (!file.delete()) {
        	logEvent("[Memory] Warning: could not delete swap file for Process " + process.getProcessId());
        }

        logEvent("[Memory] Process " + process.getProcessId() + " successfully swapped into RAM at index " + newBase);
        return true;
    }

    public void printMemoryContent() {
        for (int i = 0; i < ram.length; i++) {
            System.out.println("Slot [" + i + "]: " + ram[i]);
        }
    }
    
    public String getMemorySnapshotLine() {
        StringBuilder sb = new StringBuilder();
        sb.append("[ ");

        for (int i = 0; i < ram.length; i++) {
            Object slot = ram[i];
            if (slot == null) {
                continue;
            }
            
            if (i > 0) {
                sb.append(" \n ");
            }
            
            sb.append(i).append(":	");
            MemoryWord word = (MemoryWord) slot;
            sb.append("P").append(word.getOwnerProcessId())
              .append("/")
              .append(word.getType())
              .append("/")
              .append(word.getKey())
              .append("=")
              .append(shortValue(word.getValue()));
        }

        sb.append("\n]");
        return sb.toString();
    }

    public MemoryWord getWord(int index) {
        if (index >= 0 && index < ram.length) {
            if (ram[index] != null) {
                return (MemoryWord) ram[index];
            }
        }
        return null;
    }

    public void setWord(int index, MemoryWord word, PCB pcb) {
        if (index < pcb.getMemoryBounds().getLowerBound() || index > pcb.getMemoryBounds().getUpperBound()) {
            System.out.println("[System Call] Process " + pcb.getProcessId() + ": Memory access violation at index " + index);
        } else {
            ram[index] = word;
            System.out.println("[System Call] Process " + pcb.getProcessId() + ": Written to memory index " + index + " value: " + word.getValue());

        }
    }

    public boolean isProcessInMemory(Process process) {
        return findBaseAddress(process) != -1;
    }

    private String getSwapFileName(int pid) {
        return "swap_process_" + pid + ".ser";
    }

    private MemoryWord[] extractProcessSegment(Process process) {
        int[] bounds = getProcessBounds(process);
        if (bounds == null)
            return null;

        int size = bounds[1] - bounds[0] + 1;
        MemoryWord[] segment = new MemoryWord[size];

        for (int i = 0; i < size; i++) {
            segment[i] = (MemoryWord) ram[bounds[0] + i];
        }

        return segment;
    }
    
    private String formatDiskSegment(MemoryWord[] segment) {
        StringBuilder sb = new StringBuilder();
        sb.append("[");

        for (int i = 0; i < segment.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }

            MemoryWord w = segment[i];
            if (w == null) {
                sb.append(i).append(":null");
                continue;
            }

            sb.append(i)
              .append(":{pid=").append(w.getOwnerProcessId())
              .append(",type=").append(w.getType())
              .append(",key=").append(w.getKey())
              .append(",value=").append(shortValue(w.getValue()))
              .append("}");
        }

        sb.append("]");
        return sb.toString();
    }

    private String shortValue(Object value) {
        if (value == null) {
            return "null";
        }

        if (value instanceof Instruction) {
            return ((Instruction) value).getRawInstruction();
        }

        return String.valueOf(value);
    }

    public ArrayList<Process> getOnDiskProcesses() {
        return onDiskProcesses;
    }

    public ArrayList<MemoryRow> getAllMemoryWordsAsRows() {
        ArrayList<MemoryRow> memoryRows = new ArrayList<MemoryRow>();

        for (int i = 0; i < ram.length; i++) {
            if (ram[i] instanceof MemoryWord) {
                MemoryWord w = (MemoryWord) ram[i];
                memoryRows.add(new MemoryRow(i + "", w.getKey(), w.getValue().toString(), w.getOwnerProcessId() + "", w.getType().toString()));
            }
        }

        return memoryRows;
    }
}
