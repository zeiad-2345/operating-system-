package main;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Consumer;
import java.util.function.Function;

import models.PCB;
import models.Process;
import models.ProcessState;
import models.ResourceType;
import mutex.Mutex;
import memory.Memory;
import scheduler.Scheduler;
import systemcalls.SystemCall;
import viewModels.PcbRow;
import viewModels.QueueProcessView;
import viewModels.SimulationSnapshot;

public class SimulationEngine {
	private Memory memory;
	private SystemCall systemCall;
	private Scheduler scheduler;

	private boolean initialized;
	private boolean running;
	private boolean finished;
	private int clock;

	private String algorithm;
	private int quantum;
	private ArrayList<Process> allProcesses;
	private ArrayList<Process> pendingArrivals;
	private ArrayList<Process> finishedProcesses;
	private ArrayList<String> eventLog;
	private Consumer<SimulationSnapshot> snapshotListener;
	private BlockingQueue<String> consoleLogQueue;
	private volatile boolean waitingForConsoleInput;
	private Function<PCB, String> inputProvider;

	private String lastSwapEvent;
	public static final long EVENT_LOG_DELAY_MS = 100;

	public SimulationEngine(String algorithm, int quantum) {
		this.algorithm = algorithm;
		this.quantum = quantum;
		this.initialized = false;
		this.consoleLogQueue = new LinkedBlockingQueue<>();
		this.waitingForConsoleInput = false;
		this.inputProvider = null;
		startConsoleLogPrinter();
	}

	public void initialize() {
		// Delete previous swap files and Disk Folder
		deleteSwapFiles();
		deleteDiskFolderFiles();
		
		// Initializing the modules
		memory = new Memory();
		systemCall = new SystemCall(memory);
		systemCall.setInputRequestListener(() -> {
			waitingForConsoleInput = true;
			publishSnapshot();
		});
		systemCall.setInputReceivedListener(() -> {
			waitingForConsoleInput = false;
			publishSnapshot();
		});
		systemCall.setInputProvider(inputProvider);
		systemCall.setEventLogger(this::addLog);
		scheduler = "HRRN".equals(algorithm) ? new Scheduler(algorithm, systemCall, memory) : new Scheduler(quantum, algorithm, systemCall, memory);
		memory.setEventLogger(this::addLog);
		scheduler.setEventLogger(this::addLog);

		// Initializing the State Variables
		initialized = true;
		running = false;
		finished = false;
		clock = scheduler.getClock();

		allProcesses = new ArrayList<Process>();
		pendingArrivals = new ArrayList<Process>();
		finishedProcesses = new ArrayList<Process>();
		eventLog = new ArrayList<String>();
		lastSwapEvent = "No swap events yet.";
		waitingForConsoleInput = false;

		// Creating the processes
		Process p1 = new Process(1, new PCB(1, ProcessState.NEW, -1, null), "/programs/Program_1.txt", 0);
		Process p2 = new Process(2, new PCB(2, ProcessState.NEW, -1, null), "/programs/Program_2.txt", 1);
		Process p3 = new Process(3, new PCB(3, ProcessState.NEW, -1, null), "/programs/Program_3.txt", 4);

		allProcesses.add(p1);
		allProcesses.add(p2);
		allProcesses.add(p3);

		pendingArrivals.addAll(allProcesses);

		addLog("Simulation initialized.");
	}

	public void start() {
		ensureInitialized();
		running = true;
		addLog("Simulation started.");
	}

	public void pause() {
		ensureInitialized();
		running = false;
		addLog("Simulation paused.");
	}

	public void reset() {
		ensureInitialized();
		deleteSwapFiles();
		deleteDiskFolderFiles();
		initialize();
	}

	public void step() {
		ensureInitialized();
		running = true;

		if (finished) {
			addLog("Clock " + clock + ": simulation already finished.");
			return;
		}

		// Adding any process that should arrive now to the ready queue
		ArrayList<Process> arrivedProcesses = new ArrayList<Process>();
		for (Process process : pendingArrivals) {
			if (process.getArrivalTime() <= clock) {
				arrivedProcesses.add(process);
			}
		}

		for (Process process : arrivedProcesses) {
			boolean allocated = tryAllocateWithSwap(process);

			if (allocated && process.isInMemory()) {
				scheduler.addToReadyQueue(process);
				pendingArrivals.remove(process);
			} else {
				addLog("Clock " + clock + ": P" + process.getProcessId() + " arrived but could not be placed in memory.");
			}
		}

		// Running the scheduler's tick to update the queue and the processes
		scheduler.tick();
		clock = scheduler.getClock();
		System.out.println("MEMORY => " + memory.getMemorySnapshotLine());
		System.out.println("====================================================================================================================\n");

		// Updating Finished Processes
		for (Process process : allProcesses) {
			if (process.isFinished() && !finishedProcesses.contains(process)) {
				finishedProcesses.add(process);
			}
		}

		// Checking if all processes have been executed and done/finished
		if (finishedProcesses.size() == allProcesses.size()) {
			finished = true;
			running = false;
			deleteDiskFolderFiles();
			addLog("Clock " + clock + ": all processes finished.");
		}
	}

	public SimulationSnapshot getSnapshot() {
		ensureInitialized();

		SimulationSnapshot s = new SimulationSnapshot();

		// Simulation Info
		s.clock = clock;
		s.algorithm = algorithm;
		s.quantum = quantum;
		s.running = running;
		s.finished = finished;

		// Running Process Info
		Process runningProcess = scheduler.getRunnningProcess();
		if (runningProcess != null) {
			s.currentProcessId = "P" + runningProcess.getProcessId();
			s.currentProcessState = runningProcess.getPcb().getState().toString();
			s.currentProgramCounter = runningProcess.getPcb().getProgramCounter();
			s.currentInstruction = systemCall.readFromMemorySilent(runningProcess.getPcb().getProgramCounter(), runningProcess.getPcb());
		} else {
			s.currentProcessId = "None";
			s.currentProcessState = "IDLE";
			s.currentProgramCounter = -1;
			s.currentInstruction = "CPU Idle";
		}

		// System Event Log
		s.eventLog = new ArrayList<>(eventLog);

		// General Queues Info
		s.readyQueue = buildProcessList(scheduler.getReadyQueue());
		s.blockedQueue = buildProcessList(scheduler.getWaitingQueue());
		s.finishedQueue = buildProcessList(finishedProcesses);

		// Memory and PCB Info
		s.memoryRows = memory.getAllMemoryWordsAsRows();
		s.pcbRows = buildPcbRows(allProcesses);

		// Mutex and Hardware Info
		Mutex mutex = scheduler.getMutex();
		Process owner = mutex.getOwner(ResourceType.FILE);
		s.fileLocked = mutex.isLocked(ResourceType.FILE);
		s.fileOwner = (owner == null) ? "" : "P" + owner.getProcessId();
		s.fileWaitQueue = buildResourceWaitQueueList(mutex.getWaitingQueue(ResourceType.FILE));

		owner = mutex.getOwner(ResourceType.USER_INPUT);
		s.userInputLocked = mutex.isLocked(ResourceType.USER_INPUT);
		s.userInputOwner = (owner == null) ? "" : "P" + owner.getProcessId();
		s.userInputWaitQueue = buildResourceWaitQueueList(mutex.getWaitingQueue(ResourceType.USER_INPUT));

		owner = mutex.getOwner(ResourceType.USER_OUTPUT);
		s.userOutputLocked = mutex.isLocked(ResourceType.USER_OUTPUT);
		s.userOutputOwner = (owner == null) ? "" : "P" + owner.getProcessId();
		s.userOutputWaitQueue = buildResourceWaitQueueList(mutex.getWaitingQueue(ResourceType.USER_OUTPUT));

		s.onDiskProcesses = buildOnDiskProcessesList(memory.getOnDiskProcesses());
		s.lastSwapEvent = lastSwapEvent;

		return s;
	}

	private void ensureInitialized() {
		if (!initialized) {
			throw new IllegalStateException("Call initialize() before using the engine.");
		}
	}

	private ArrayList<QueueProcessView> buildProcessList(List<Process> processes) {
		ArrayList<QueueProcessView> list = new ArrayList<>();
		for (Process p : processes) {
			list.add(new QueueProcessView("P" + p.getProcessId(), p.getPcb().getProgramCounter()));
		}
		return list;
	}

	private List<String> buildResourceWaitQueueList(Queue<Process> processes) {
		List<String> list = new ArrayList<>();
		for (Process p : processes) {
			list.add("P" + p.getProcessId());
		}
		return list;
	}

	private List<String> buildOnDiskProcessesList(ArrayList<Process> processes) {
		List<String> list = new ArrayList<>();
		for (Process p : processes) {
			list.add("P" + p.getProcessId());
		}
		return list;
	}

	private ArrayList<PcbRow> buildPcbRows(ArrayList<Process> processes) {
		ArrayList<PcbRow> list = new ArrayList<>();
		for (Process p : processes) {
			list.add(new PcbRow("P" + p.getProcessId(), p.getPcb().getState().toString(),
					p.getPcb().getProgramCounter(), (p.isInMemory()) ? "Yes" : "No", "T=" + p.getArrivalTime()));
		}
		return list;
	}

	private void deleteSwapFiles() {
	    File folder = new File(".");

	    File[] files = folder.listFiles();

	    if (files == null) return;

	    for (File file : files) {
	        String name = file.getName();

	        if (name.startsWith("swap_process_") && name.endsWith(".ser")) {
	            file.delete();
	        }
	    }
	}
	
	private void deleteDiskFolderFiles() {
		File folder = new File("DISK_FOLDER");

		File[] files = folder.listFiles();

		if (files == null)
			return;

		for (File file : files) {
			if (file.isFile()) {
				file.delete();
			}
		}
	}
	
	private boolean tryAllocateWithSwap(Process process) {
		boolean allocated = memory.allocateProcess(process);

		while (!allocated) {
			Process chosenProcess = chooseVictim();
			if (chosenProcess == null) {
				return false;
			}

			if (!memory.swapOut(chosenProcess)) {
				return false;
			}

			allocated = memory.allocateProcess(process);
		}

		return true;
	}

	private Process chooseVictim() {
		for (Process process : allProcesses) {
			if (process.isInMemory() && 
				process.getPcb().getState().equals(ProcessState.READY) && 
				!process.equals(scheduler.getRunnningProcess())) {
				return process;
			}
		}
		
		for (Process process : allProcesses) {
			if (process.isInMemory() && 
				process.getPcb().getState().equals(ProcessState.WAITING)) {
				return process;
			}
		}
		
		return null;
	}

	public boolean isRunning() {
		return running;
	}

	public boolean isFinished() {
		return finished;
	}

	public int getClock() {
		return clock;
	}
	
	public boolean isWaitingForConsoleInput() {
		return waitingForConsoleInput;
	}
	
	public void setInputProvider(Function<models.PCB, String> inputProvider) {
		this.inputProvider = inputProvider;
		if (systemCall != null) {
			systemCall.setInputProvider(inputProvider);
		}
	}

	public void addLog(String msg) {
		eventLog.add(msg);
		System.out.println(msg);
		String lower = msg.toLowerCase();
		if (lower.contains("swap")) {
			lastSwapEvent = msg;
		}
		publishSnapshot();
	}
	
	private void startConsoleLogPrinter() {
		Thread printer = new Thread(() -> {
			while (true) {
				try {
					String message = consoleLogQueue.take();
					System.out.println(message);
					System.out.flush();
					Thread.sleep(EVENT_LOG_DELAY_MS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					break;
				}
			}
		}, "simulation-console-log-printer");
		printer.setDaemon(true);
		printer.start();
	}

	public void setSnapshotListener(Consumer<SimulationSnapshot> snapshotListener) {
		this.snapshotListener = snapshotListener;
	}

	private void publishSnapshot() {
		if (snapshotListener != null) {
			snapshotListener.accept(getSnapshot());
		}
	}
}
