package mutex;

import java.util.ArrayList;
import java.util.Queue;
import java.util.function.Consumer;

import models.ResourceType;
import models.Process;
import models.ProcessState;
import scheduler.*;
public class Mutex {
	
	private MutexResource fileMutexResource;
	private MutexResource userInputMutexResource;
	private MutexResource userOutputMutexResource;
	private Scheduler scheduler;
	private Consumer<String> eventLogger;
	
	public Mutex(Scheduler s) {
		scheduler=s;
		fileMutexResource = new MutexResource(ResourceType.FILE);
		userInputMutexResource = new MutexResource(ResourceType.USER_INPUT);
		userOutputMutexResource = new MutexResource(ResourceType.USER_OUTPUT);
		eventLogger = null;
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

	// If the resource is available it reserves the resource for the process
	// If the resource is unavailable it adds the process to the resources' waiting queue 
	// and sets the state of the process to WAITING, the component using the Mutex MUST add this process to the General Blocked Queue
	public void semWait(ResourceType resourceType, Process process) {
		MutexResource resource = getResource(resourceType);
		Process owner = resource.getOwner();
		logEvent("Clock " + scheduler.getClock() + ": P" + process.getProcessId() + " requests " + resourceType + ".");
		if (owner == process) {
			logEvent("Clock " + scheduler.getClock() + ": P" + process.getProcessId() + " already owns " + resourceType + "; request ignored.");
			return;
		}
		
		if (resource.isLocked()) {
			process.getPcb().setState(ProcessState.WAITING);
			resource.addToWaitingQueue(process);
			
			scheduler.addToWaitingQueue(process);
			logEvent("Clock " + scheduler.getClock() + ": P" + process.getProcessId() + " blocked on " + resourceType + ".");
		} else {
			resource.lock(process);
			logEvent("Clock " + scheduler.getClock() + ": P" + process.getProcessId() + " acquired " + resourceType + ".");
		}
	}

	// If no other processes were waiting, it unlocks the resource
	// If there is a next Process in the Waiting Queue it locks the resource for that process
	public void semSignal(ResourceType resourceType) {
		MutexResource resource = getResource(resourceType);
		Process previousOwner = resource.getOwner();
		
		if (resource.hasWaitingProcesses()) {
			Process curProcess = resource.pollNextProcess(); // removes the next process from the waiting queue
			resource.lock(curProcess);
			curProcess.getPcb().setState(ProcessState.READY);
			ArrayList<Process> w = scheduler.getWaitingQueue();
			w.remove(curProcess);
			scheduler.setWaitingQueue(w);
			
			scheduler.addToReadyQueue(curProcess);
			logEvent("Clock " + scheduler.getClock() + ": " + resourceType + " released by P" + (previousOwner == null ? "?" : previousOwner.getProcessId()) + " and granted to P" + curProcess.getProcessId() + ".");
		} else {
			resource.unlock();
			logEvent("Clock " + scheduler.getClock() + ": " + resourceType + " released by P" + (previousOwner == null ? "?" : previousOwner.getProcessId()) + " and now unlocked.");
		}
	}

	public boolean isLocked(ResourceType resource) {
		return getResource(resource).isLocked();
	}

	public Process getOwner(ResourceType resource) {
		return getResource(resource).getOwner();
	}

	public Queue<Process> getWaitingQueue(ResourceType resource) {
		return getResource(resource).getWaitQueue();
	}
	
	public void releaseOwnedResources(Process process) {
		if (process == null) {
			return;
		}

		releaseIfOwned(ResourceType.FILE, process);
		releaseIfOwned(ResourceType.USER_INPUT, process);
		releaseIfOwned(ResourceType.USER_OUTPUT, process);
	}

	public void printBlockedQueues() {
		printQueueForResource(fileMutexResource);
		printQueueForResource(userInputMutexResource);
		printQueueForResource(userOutputMutexResource);
	}
	
	private MutexResource getResource(ResourceType resource) {
		switch (resource) {
			case FILE: return fileMutexResource;
			case USER_INPUT: return userInputMutexResource;
			case USER_OUTPUT: return userOutputMutexResource;
			default:
				throw new IllegalArgumentException("Unexpected value: " + resource);
		}
	}
	
	private void printQueueForResource(MutexResource resource) {
	    System.out.print(resource.getResourceType() + ": ");

	    Queue<Process> queue = resource.getWaitQueue();

	    if (queue.isEmpty()) {
	        System.out.println("empty");
	        return;
	    }

	    for (Process p : queue) {
	        System.out.print(p.getPcb().getProcessId() + " ");
	    }

	    System.out.println();
	}
	
	private void releaseIfOwned(ResourceType resourceType, Process process) {
		if (getOwner(resourceType) == process) {
			semSignal(resourceType);
		}
	}
}