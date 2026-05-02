package systemcalls;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Scanner;
import java.util.function.Consumer;
import java.util.function.Function;

import memory.Memory;
import models.PCB;
import models.Instruction;
import models.MemoryWord;
import models.MemoryWordType;

public class SystemCall {
    private Memory memory;
    Scanner sc;
    private Runnable inputRequestListener;
    private Runnable inputReceivedListener;
    private Function<PCB, String> inputProvider;
    private Consumer<String> eventLogger;

    public SystemCall(Memory memory) {
        this.memory = memory;
        this.sc = new Scanner(System.in);
        this.inputRequestListener = null;
        this.inputReceivedListener = null;
        this.inputProvider = null;
        this.eventLogger = null;

        File dir = new File("DISK_FOLDER");
        if (!dir.exists()) {
            dir.mkdirs(); 
        }
    }   
    
    public void setInputRequestListener(Runnable inputRequestListener) {
        this.inputRequestListener = inputRequestListener;
    }

    public void setInputReceivedListener(Runnable inputReceivedListener) {
        this.inputReceivedListener = inputReceivedListener;
    }
    
    public void setInputProvider(Function<PCB, String> inputProvider) {
        this.inputProvider = inputProvider;
    }
    
    public void setEventLogger(Consumer<String> eventLogger) {
        this.eventLogger = eventLogger;
    }

    private void logEvent(String message) {
        if (eventLogger != null) {
            eventLogger.accept(message);
        }
    }

    public String screadfromdisk(String filename, PCB pcb) {
    
    String path = "DISK_FOLDER/" + filename + ".txt";
    StringBuilder sb = new StringBuilder();

    try (BufferedReader br = new BufferedReader(new FileReader(path))) {
        String line;
        
        while ((line = br.readLine()) != null) {
            sb.append(line).append("\n");
        }
        
        logEvent("[System Call] Data retrieved for Process: " + pcb.getProcessId());
        return sb.toString();
        
    } catch (IOException e) {
        System.err.println("[System Call] Error: File not found at " + path+"\n" + e.getMessage());
        return null;
    }

}

    public void writeToDisk(String filename, String data, PCB pcb){
        String fullPath = "DISK_FOLDER/" + filename +".txt";

        try(FileWriter fileWriter = new FileWriter(fullPath)){
            fileWriter.write(data);
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Data written to disk successfully.");
        }
        catch(IOException e){
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Error writing to disk: " +'\n' + e.getMessage());
        }
    
    }

    //This is the architecture for read from memory and interpreter should adapt to this architecture, 
    // if there is a variable name we call the second method, if there is an index we call the first method
    public String readFromMemory(int index, PCB pcb){
        if(index<pcb.getMemoryBounds().getLowerBound()||index>pcb.getMemoryBounds().getUpperBound()){
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Memory access violation at index " + index);
            return null;
        }
        
        MemoryWord word = memory.getWord(index);
        if (word == null) {
            logEvent("[System Call] Process " + pcb.getProcessId() + ": Memory slot " + index + " is empty.");
            return null;
        }

        Object value = word.getValue();

        if (value instanceof Instruction) {
            String raw = ((Instruction) value).getRawInstruction();
            logEvent("[System Call] Process " + pcb.getProcessId() + ": Read instruction from memory index " + index + " value: " + raw);
            return raw;
        }

        String str = String.valueOf(value);
        logEvent("[System Call] Process " + pcb.getProcessId() + ": Read from memory index " + index + " value: " + str);
        return str;
    }
    
    //if there is structure we know exactly where to look for the variable, if not we have to loop through the variables and check their names
    //PCB 4 then Variables 3 and the rest are instructions, so we loop from 4 to 6 and check the keys of the variables
    public String readFromMemory(String s, PCB pcb){
        int startOfVariables = pcb.getMemoryBounds().getLowerBound() + 4;
        for(int i = startOfVariables; i < startOfVariables + 3; i++){
            MemoryWord word = memory.getWord(i);
            if(word != null && s.equals(word.getKey())) {
            	return String.valueOf(word.getValue());
            }

        }
        System.out.print("[System Call] Process " +pcb.getProcessId() + ": Variable " + s + " not found in memory.");
        return null;



    }
    
    //the interpreter needs to make sure of the edge cases whether its empty or not and so on...
    //only use this if absolutely necessary, otherwise use the one without indexing and let the system call handle the indexing and edge cases
    public void writeToMemory(int index, String value, PCB pcb,MemoryWordType type,String key){
        if(index<pcb.getMemoryBounds().getLowerBound()||index>pcb.getMemoryBounds().getUpperBound()){
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Memory access violation at index " + index);
        }
        else{
            
            MemoryWord newWord = new MemoryWord(key,value,pcb.getProcessId(),type);
            memory.setWord(index, newWord, pcb);
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Written to memory index " + index + " value: " + value);
        }
    }
    
    //assuming that the memory word is null if it is empty and that the key is the name of the variable, we loop through the variables and find 
    // the first empty slot or the slot with the same key and write in it
    //if type is pcb then we initialize pcb into this sh  
    public void writeToMemory(String value, PCB pcb,MemoryWordType type,String key){
        if(pcb.getState() == null || pcb.getMemoryBounds() == null||pcb.getProgramCounter() < 0||pcb.getProcessId() < 0){
            logEvent("[System Call] Process " +pcb.getProcessId() + ": PCB not properly initialized.");
            return;
        }
        
        int startOfVariables = pcb.getMemoryBounds().getLowerBound() + 4;
        int startOfPcb = pcb.getMemoryBounds().getLowerBound();
        int startOfInstructions = pcb.getMemoryBounds().getLowerBound() + 4 + 3;
        int end = pcb.getMemoryBounds().getUpperBound();
        if(type ==MemoryWordType.INSTRUCTION){
            for(int i = startOfInstructions;i<=end;i++){
                if(memory.getWord(i)==null || memory.getWord(i).getType()==MemoryWordType.EMPTY){
                    MemoryWord newWord = new MemoryWord(key,value,pcb.getProcessId(),type);
                    memory.setWord(i, newWord, pcb);
                    logEvent("[System Call] Process " +pcb.getProcessId() + ": Written instruction to memory index " + i + " value: " + value);
                    return;
                }
            }
            logEvent("[System Call] Process " +pcb.getProcessId() + ": No space to write instruction in memory.");
        }
        else if(type == MemoryWordType.VARIABLE){
            MemoryWord newWord = new MemoryWord(key,value,pcb.getProcessId(),type);
            for(int i = startOfVariables;i<startOfInstructions;i++){ //to check if var already exists and update it
                if(memory.getWord(i)!=null && memory.getWord(i).getType()==MemoryWordType.VARIABLE && memory.getWord(i).getKey().equals(key)){
                    memory.setWord(i, newWord, pcb);
                    logEvent("[System Call] Process " +pcb.getProcessId() + ": Updated variable in memory index " + i + " value: " + value);
                    return;
                }
            }
            for(int i = startOfVariables;i<startOfInstructions;i++){
                if(memory.getWord(i)==null || memory.getWord(i).getType()==MemoryWordType.EMPTY){
                    memory.setWord(i, newWord, pcb);
                    logEvent("[System Call] Process " +pcb.getProcessId() + ": Written variable to memory index " + i + " value: " + value);
                    return;
                }
            }
            logEvent("[System Call] Process " +pcb.getProcessId() + ": No space to write variable in memory.");

        }
        else if(type == MemoryWordType.PCB){
            MemoryWord pid = new MemoryWord("ID",pcb.getProcessId(),pcb.getProcessId(),MemoryWordType.PCB);
            MemoryWord state = new MemoryWord("STATE",pcb.getState(),pcb.getProcessId(),MemoryWordType.PCB);
            MemoryWord pc = new MemoryWord("PC",pcb.getProgramCounter(),pcb.getProcessId(),MemoryWordType.PCB);
            MemoryWord memoryBounds = new MemoryWord("BOUNDS",pcb.getMemoryBounds(),pcb.getProcessId(),MemoryWordType.PCB);

            memory.setWord(startOfPcb,pid,pcb);
            memory.setWord(startOfPcb+1,state,pcb);
            memory.setWord(startOfPcb+2,pc,pcb);
            memory.setWord(startOfPcb+3,memoryBounds,pcb);
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Written PCB to memory.");

        }
    }

    public String getInput(PCB pcb){
    	
    	if (inputRequestListener != null) {
            inputRequestListener.run();
        }
        
    	 String input;
         if (inputProvider != null) {
             input = inputProvider.apply(pcb);
             if (input == null) {
                 input = "";
             }
         } else {
             System.out.print("[System Call] Process " + pcb.getProcessId() + ": [CONSOLE INPUT] Please enter input: ");
             input = sc.nextLine();
         }
        logEvent("[System Call] Process " +pcb.getProcessId() + ": Input received: " + input);
        
        if (inputReceivedListener != null) {
            inputReceivedListener.run();
        }
        
        return input;
    }
    //for variable as input
    public void print(String s,PCB pcb){
        if(readFromMemory(s, pcb)==null){
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Variable " + s + " not found in memory.");
            return;
        }
        else{
        logEvent("[System Call] Process " +pcb.getProcessId() + ": [OUTPUT] " + readFromMemory(s,pcb));
        }
    }

    //if i = 0 print directly with index/ i=1 print using immediate addressing
    public void print(int num,PCB pcb,int i){
        if(i==0){
            if(readFromMemory(num, pcb)==null){
                logEvent("[System Call] Process " +pcb.getProcessId() + ": Memory index " + num + " is empty.");
                return;
            }
            else{
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Output: " + readFromMemory(num,pcb));
            }
        }
        else if(i==1){
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Output: " + num);
        }
        else{
            logEvent("[System Call] Process " +pcb.getProcessId() + ": Incorrect input");
        }

    }

    // UI helper same behavior as readFromMemory(index, pcb) but without printing side effects.
    public String readFromMemorySilent(int index, PCB pcb){
        if(index<pcb.getMemoryBounds().getLowerBound()||index>pcb.getMemoryBounds().getUpperBound()){
            return null;
        }

        MemoryWord word = memory.getWord(index);
        if (word == null) {
            return null;
        }

        Object value = word.getValue();

        if (value instanceof Instruction) {
            return ((Instruction) value).getRawInstruction();
        }

        return String.valueOf(value);
    }

}
