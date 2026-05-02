package scheduler;

import models.Process;
import models.ProcessState;
import mutex.Mutex;
import interpreter.Interpreter;
import memory.Memory;
import systemcalls.SystemCall;
import java.util.*;
import java.util.function.Consumer;

public class Scheduler {
    private ArrayList<Process> readyQueue;
    private ArrayList<Process> waitingQueue;
    private Process runningProcess;
    private int clock;
    private int quantum;
    private String algorithm;
    private int timeInCurrentQuantum;
    private Interpreter interpreter;
    private Mutex mutex;
    private Memory memory;
    private Consumer<String> eventLogger; 

    // MLFQ-only fields
    private ArrayList<ArrayList<Process>> mlfqLevels;
    private HashMap<Process, Integer> processLevel; // tracks each process's current level
    private int runningLevel = -1;
    private static final int NUM_LEVELS = 4;

    public Scheduler(int quantum, String algorithm, SystemCall sc, Memory memory) {
        this.readyQueue = new ArrayList<>();
        this.waitingQueue = new ArrayList<>();
        this.runningProcess = null;
        this.clock = 0;
        this.quantum = quantum;
        this.algorithm = algorithm;
        this.timeInCurrentQuantum = 0;
        this.memory = memory;
        this.mutex = new Mutex(this);
        this.interpreter = new Interpreter(sc, this.mutex);
        this.eventLogger = null;

        if (algorithm.equals("MLFQ")) {
            mlfqLevels = new ArrayList<>();
            for (int i = 0; i < NUM_LEVELS; i++) mlfqLevels.add(new ArrayList<>());
            processLevel = new HashMap<>();
        }
    }

    public Scheduler(String algorithm, SystemCall sc, Memory memory) {
        this(0, algorithm, sc, memory);
    }
    
    public void setEventLogger(Consumer<String> eventLogger) {
        this.eventLogger = eventLogger;
        this.mutex.setEventLogger(eventLogger);
    }

    private void logEvent(String message) {
        if (eventLogger != null) {
            eventLogger.accept(message);
        } else {
            System.out.println(message);
        }
    }
    
    private String queueToString(List<Process> queue) {
        if (queue == null || queue.isEmpty()) {
            return "[]";
        }

        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < queue.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            Process p = queue.get(i);
            sb.append("P").append(p.getProcessId());
        }
        sb.append("]");
        return sb.toString();
    }

    public void addToReadyQueue(Process p) {
        p.getPcb().setState(ProcessState.READY);
        memory.updateProcessState(p, ProcessState.READY);
        logEvent("Clock " + clock + ": P" + p.getProcessId() + " moved to READY queue.");
        if (algorithm.equals("MLFQ")) {
            // New arrivals go to level 0; returning blocked processes resume at their saved level
            int level = processLevel.getOrDefault(p, 0);
            processLevel.put(p, level);
            mlfqLevels.get(level).add(p);
        } else {
            readyQueue.add(p);
        }
    }

    public void addToWaitingQueue(Process p) {
        p.getPcb().setState(ProcessState.WAITING);
        memory.updateProcessState(p, ProcessState.WAITING);
        waitingQueue.add(p);
        logEvent("Clock " + clock + ": P" + p.getProcessId() + " moved to WAITING queue.");
    }

    public void tick() {
    	logEvent("Clock " + clock + ": scheduler tick start.");
    	
        if (runningProcess == null) {
            Decide();
            timeInCurrentQuantum = 0;
        }

        if (runningProcess == null) {
            clock++;
            logEvent("Clock " + clock + ": CPU idle. Ready=" + getReadyProcessCount() + ", Blocked=" + waitingQueue.size() + ".");
            return;
        }
        
        logEvent("Clock " + clock + ": executing P" + runningProcess.getProcessId() + ".");
        boolean shouldAdvancePC = interpreter.execute(runningProcess);

        if (shouldAdvancePC) {
            int currentPC = runningProcess.getPcb().getProgramCounter();
            runningProcess.getPcb().setProgramCounter(currentPC + 1);
            memory.updateProgramCounter(runningProcess, currentPC + 1);
            runningProcess.setRemainingTime(runningProcess.getRemainingTime() - 1);
            logEvent("Clock " + clock + ": P" + runningProcess.getProcessId() + " advanced to PC " + runningProcess.getPcb().getProgramCounter() + ".");
        }

        clock++;
        timeInCurrentQuantum++;

        if (runningProcess.getRemainingTime() <= 0) {
            memory.deallocateProcess(runningProcess);
            if (algorithm.equals("MLFQ")) processLevel.remove(runningProcess);
            logEvent("Clock " + clock + ": P" + runningProcess.getProcessId() + " finished.");
            runningProcess = null;
            runningLevel = -1;
        } else if (runningProcess.getPcb().getState() == ProcessState.WAITING) {
            // Level is preserved in processLevel map; resumes at same level
        	logEvent("Clock " + clock + ": P" + runningProcess.getProcessId() + " blocked.");
            runningProcess = null;
            runningLevel = -1;
        } else if (algorithm.equals("Round Robin") && timeInCurrentQuantum >= quantum) {
            addToReadyQueue(runningProcess);
            logEvent("Clock " + clock + ": Round Robin quantum expired for P" + runningProcess.getProcessId() + ".");
            runningProcess = null;
        } else if (algorithm.equals("MLFQ") && timeInCurrentQuantum >= getMlfqQuantumForLevel(runningLevel)) {
            // Quantum expired → demote (capped at last level, which behaves as RR)
            int nextLevel = Math.min(runningLevel + 1, NUM_LEVELS - 1);
            processLevel.put(runningProcess, nextLevel);
            runningProcess.getPcb().setState(ProcessState.READY);
            memory.updateProcessState(runningProcess, ProcessState.READY);
            mlfqLevels.get(nextLevel).add(runningProcess);
            logEvent("Clock " + clock + ": MLFQ demoted P" + runningProcess.getProcessId() + " to level " + nextLevel + ".");
            runningProcess = null;
            runningLevel = -1;
        }
        
        logEvent("Clock " + clock + ": scheduler tick end. Running=" + (runningProcess == null ? "CPU idle" : ("P" + runningProcess.getProcessId())) + ", Ready=" + getReadyProcessCount() + ", Blocked=" + waitingQueue.size() + ".");
        System.out.println("\n====================================================================================================================");
        System.out.println("Clock " + clock + ":\nQUEUES => READY=" + queueToString(getReadyQueue()) + ", BLOCKED=" + queueToString(waitingQueue) + ".");
    }

    public void Decide() {
    	logEvent("Clock " + clock + ": scheduler deciding next process.");
    	
        if (algorithm.equals("MLFQ")) {
            MLFQ();
        } else if (readyQueue.isEmpty()) {
        	logEvent("Clock " + clock + ": no process in READY queue.");
            return;
        } else if (algorithm.equals("HRRN")) {
            HRRN();
        } else if (algorithm.equals("Round Robin")) {
            RoundRobin();
        }
        
        Process selected = getRunnningProcess();
		if (selected != null && !selected.isInMemory()) {
			boolean swappedIn = memory.swapIn(selected);
			
			if (!swappedIn) {
				Process chosenProcess = chooseVictim();
				if (chosenProcess != null) {
					memory.swapOut(chosenProcess);
					logEvent("Clock " + clock + ": P" + chosenProcess.getProcessId() + " selected as swap victim.");
				}
				swappedIn = memory.swapIn(selected);
			}

            if (!swappedIn) {
                selected.getPcb().setState(ProcessState.READY);
                if (algorithm.equals("MLFQ")) {
                    int level = processLevel.getOrDefault(selected, Math.max(runningLevel, 0));
                    mlfqLevels.get(level).add(0, selected);
                } else {
                    readyQueue.add(0, selected);
                }
                logEvent("Clock " + clock + ": P" + selected.getProcessId() + " could not be dispatched because swap-in failed.");
                runningProcess = null;
                runningLevel = -1;
                return;
            }
		}
		
		if (runningProcess != null) {
			memory.updateProcessState(runningProcess, ProcessState.RUNNING);
			logEvent("Clock " + clock + ": P" + runningProcess.getProcessId() + " is RUNNING.");
		}
    }

    private void RoundRobin() {
        runningProcess = readyQueue.remove(0);
        runningProcess.getPcb().setState(ProcessState.RUNNING);
        logEvent("Clock " + clock + ": Round Robin selected P" + runningProcess.getProcessId() + ".");
    }

    private void HRRN() {
        Process best = null;
        double bestRatio = -1.0;

        for (Process p : readyQueue) {
            int timeExecuted = p.getBurstTime() - p.getRemainingTime();
            int waitingTime = clock - p.getArrivalTime() - timeExecuted;
            double ratio = (double) (waitingTime + p.getBurstTime()) / p.getBurstTime();

            if (ratio > bestRatio) {
                bestRatio = ratio;
                best = p;
            }
        }

        readyQueue.remove(best);
        runningProcess = best;
        runningProcess.getPcb().setState(ProcessState.RUNNING);
        logEvent("Clock " + clock + ": HRRN selected P" + runningProcess.getProcessId() + ".");
    }

    private void MLFQ() {
        for (int i = 0; i < NUM_LEVELS; i++) {
            if (!mlfqLevels.get(i).isEmpty()) {
                runningProcess = mlfqLevels.get(i).remove(0);
                runningLevel = i;
                runningProcess.getPcb().setState(ProcessState.RUNNING);
                logEvent("Clock " + clock + ": MLFQ selected P" + runningProcess.getProcessId() + " from level " + i + ".");
                return;
            }
        }
    }

	public ArrayList<Process> getReadyQueue() {
		if (!algorithm.equals("MLFQ")) {
            return readyQueue;
        }

        ArrayList<Process> flattened = new ArrayList<>();
        for (int i = 0; i < NUM_LEVELS; i++) {
            flattened.addAll(mlfqLevels.get(i));
        }
        return flattened;
	}

	public void setReadyQueue(ArrayList<Process> readyQueue) {
		this.readyQueue = readyQueue;
	}

	public ArrayList<Process> getWaitingQueue() {
		return waitingQueue;
	}

	public void setWaitingQueue(ArrayList<Process> waitingQueue) {
		this.waitingQueue = waitingQueue;
	}
    
	public Process getRunnningProcess() {
		return runningProcess;
	}

	public Mutex getMutex() {
		return mutex;
	}
	
	public int getClock() {
		return clock;
	}
	
	private Process chooseVictim() {
		for (Process process : getReadyQueue()) {
			if (process.isInMemory() && !process.equals(getRunnningProcess())) {
				return process;
			}
		}
		
		for (Process process : getWaitingQueue()) {
			if (process.isInMemory()) {
				return process;
			}
		}
		
		return null;
	}
	
	private int getReadyProcessCount() {
        if (!algorithm.equals("MLFQ")) {
            return readyQueue.size();
        }

        int count = 0;
        for (int i = 0; i < NUM_LEVELS; i++) {
            count += mlfqLevels.get(i).size();
        }
        return count;
    }

    private int getMlfqQuantumForLevel(int level) {
        int baseQuantum = Math.max(1, quantum);
        return baseQuantum * (1 << Math.max(level, 0));
    }

}