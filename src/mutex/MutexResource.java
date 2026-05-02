package mutex;

import java.util.LinkedList;
import java.util.Queue;

import models.ResourceType;
import models.Process;

public class MutexResource {
	private ResourceType resourceType;
	private boolean locked;
	
	private Process owner;
	private Queue<Process> waitQueue;
	
	public MutexResource(ResourceType resourceType) {
		this.resourceType = resourceType;
		this.locked = false;
		this.owner = null;
		waitQueue = new LinkedList<>();
	}

	public ResourceType getResourceType() {
		return resourceType;
	}

	public boolean isLocked() {
		return locked;
	}

	public Process getOwner() {
		return owner;
	}

	public Queue<Process> getWaitQueue() {
		return waitQueue;
	}
	
	public void lock(Process process) {
		this.locked = true;
		this.owner = process;
	}
	
	public void unlock() {
		this.locked = false;
		this.owner = null;
	}
	
	public void addToWaitingQueue(Process process) {
		waitQueue.add(process);
	}
	
	public Process pollNextProcess() {
		return waitQueue.poll();
	}
	
	public boolean hasWaitingProcesses() {
		return !waitQueue.isEmpty();
	}
}
