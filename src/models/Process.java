package models;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Serializable;
import java.util.ArrayList;

public class Process implements Serializable {
    private int processId;
    private PCB pcb;
    private ArrayList<Instruction> instructions;
    private String filePath;
    private int arrivalTime;
    private int burstTime;
    private int remainingTime;
    private boolean inMemory;
    private boolean finished;
    
    public Process(int processId, PCB pcb, String filePath, int arrivalTime) {
        this.processId = processId;
        this.pcb = pcb;
        this.arrivalTime = arrivalTime;
        this.filePath = filePath;
        this.instructions = parseFile(filePath);
        this.burstTime = instructions.size();
        this.remainingTime = instructions.size();
        this.inMemory = false;
        this.finished = false;
    }

    private static ArrayList<Instruction> parseFile(String filePath) {
        ArrayList<Instruction> result = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(Process.class.getResourceAsStream(filePath)))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (!line.isEmpty()) {
                    result.add(new Instruction(line));
                }
            }
        } catch (IOException e) {
            System.out.println("Error reading program file: " + filePath);
        }
        return result;
    }

    
    public int getProcessId() { return processId; }
    public PCB getPcb() { return pcb; }
    public ArrayList<Instruction> getInstructions() { return instructions; }
    public String getFilePath() { return filePath; }
    public int getArrivalTime() { return arrivalTime; }
    public int getBurstTime() { return burstTime; }
    public int getRemainingTime() { return remainingTime; }
    public boolean isInMemory() { return inMemory; }
    public boolean isFinished() { return finished; }

   
    public void setProcessId(int processId) { this.processId = processId; }
    public void setPcb(PCB pcb) { this.pcb = pcb; }
    public void setInstructions(ArrayList<Instruction> instructions) { this.instructions = instructions; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
    public void setArrivalTime(int arrivalTime) { this.arrivalTime = arrivalTime; }
    public void setBurstTime(int burstTime) { this.burstTime = burstTime; }
    public void setRemainingTime(int remainingTime) { this.remainingTime = remainingTime; }
    public void setInMemory(boolean inMemory) { this.inMemory = inMemory; }
    public void setFinished(boolean finished) { this.finished = finished; }
}