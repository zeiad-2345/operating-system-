package interpreter;

import models.*;
import models.Process;
import mutex.Mutex;
import systemcalls.SystemCall;

public class Interpreter {
	SystemCall sc;
	Mutex m;
	private static final int MAX_INVALID_INPUT_ATTEMPTS = 3;

	public Interpreter(SystemCall SC, Mutex M){
		this.sc=SC;
		this.m=M;
	}
	
	public Boolean execute(Process process) {
	    int pc = process.getPcb().getProgramCounter();
	    String word = sc.readFromMemory(pc, process.getPcb());
	    if (word == null || word.trim().isEmpty()) {
	    	System.out.println("[Interpreter] Empty or invalid instruction at PC " + pc + " for Process " + process.getProcessId());
	    	return false;
	    }
	    String[] split = word.split(" ");
	    
		String firstWord = split[0];
	    switch (firstWord) {
	        case "print":
	        	if (split.length < 2) {
					System.out.println("[Interpreter] Malformed print instruction: " + word);
					return false;
				}
				sc.print(split[1], process.getPcb());
				break;
	        case "assign":
	        	if (split.length < 3) {
					System.out.println("[Interpreter] Malformed assign instruction: " + word);
					return false;
				}

				String variableName = split[1];
				String rhs = split[2];
				String value;

				if ("input".equals(rhs)) {
					value = sc.getInput(process.getPcb());
				} else if ("readFile".equals(rhs)) {
					if (split.length < 4) {
						System.out.println("[Interpreter] Malformed assign readFile instruction: " + word);
						return false;
					}

					String fileName = resolveOperand(split[3], process.getPcb());
					value = readFileWithRetries(process, fileName, word);
					if (value == null) {
						return false;
					}
				} else {
					value = resolveOperand(rhs, process.getPcb());
				}
				
				sc.writeToMemory(value, process.getPcb(), MemoryWordType.VARIABLE, variableName);
	            break;
	        case "writeFile":
	        	if (split.length < 3) {
					System.out.println("[Interpreter] Malformed writeFile instruction: " + word);
					return false;
				}

				String fileNameWrite = resolveOperand(split[1], process.getPcb());
				String data = resolveOperand(split[2], process.getPcb());
				sc.writeToDisk(normalizeFileName(fileNameWrite), data, process.getPcb());
	            break;
	        case "readFile":
	        	if (split.length < 2) {
					System.out.println("[Interpreter] Malformed readFile instruction: " + word);
					return false;
				}

				String fileNameRead = resolveOperand(split[1], process.getPcb());
				if (readFileWithRetries(process, fileNameRead, word) == null) {
					return false;
				}
	        	break;
	        case "printFromTo":
	        	if (split.length < 3) {
					System.out.println("[Interpreter] Malformed printFromTo instruction: " + word);
					return false;
				}
	        	
	        	String fromValue = resolveOperand(split[1], process.getPcb());
				String toValue = resolveOperand(split[2], process.getPcb());
				Integer x = readIntegerWithRetries(process, "from", fromValue);
				Integer y = readIntegerWithRetries(process, "to", toValue);
				if (x == null || y == null) {
					terminateProcessForInvalidInput(process, word);
					return false;
				}

				if (y < x) {
					System.out.println("[Interpreter] Process " + process.getProcessId()
							+ ": printFromTo received reversed bounds (" + x + ", " + y
							+ "). Swapping values.");
					int temp = x;
					x = y;
					y = temp;
				}
	        	
	            for(int i = x; i <= y; i++){
	            	sc.print(i,process.getPcb(),1);
	            }
	            break;
	        case "semWait":
	        	if (split.length < 2) {
					System.out.println("[Interpreter] Malformed semWait instruction: " + word);
					return false;
				}
	        	
	        	ResourceType r1 = ResourceType.parseResource(split[1]);
	            m.semWait(r1, process);
	            break;
	        case "semSignal":
	        	if (split.length < 2) {
					System.out.println("Malformed semSignal instruction: " + word);
					return false;
				}
	        	
	        	ResourceType r2 = ResourceType.parseResource(split[1]);
	        	m.semSignal(r2);	    
	        	break;
	        default:
	            System.out.println("Unknown instruction: " + firstWord);
				return false;
	    }
		return true;
	}
	
	private String resolveOperand(String operand, PCB pcb) {
		String value = sc.readFromMemory(operand, pcb);
		return value != null ? value : operand;
	}

	private String normalizeFileName(String fileName) {
		if (fileName == null) {
			return "";
		}

		String normalized = fileName.trim();
		if (normalized.endsWith(".txt")) {
			normalized = normalized.substring(0, normalized.length() - 4);
		}

		return normalized;
	}
	
	private Integer readIntegerWithRetries(Process process, String label, String initialValue) {
		String value = initialValue;
		for (int attempt = 1; attempt <= MAX_INVALID_INPUT_ATTEMPTS; attempt++) {
			try {
				return Integer.parseInt(value);
			} catch (NumberFormatException ex) {
				System.out.println("[Interpreter] Process " + process.getProcessId() + ": invalid " + label
						+ " value '" + value + "' for printFromTo (attempt " + attempt + "/"
						+ MAX_INVALID_INPUT_ATTEMPTS + ").");
				if (attempt < MAX_INVALID_INPUT_ATTEMPTS) {
					value = sc.getInput(process.getPcb());
				}
			}
		}

		return null;
	}

	private String readFileWithRetries(Process process, String initialFileName, String instruction) {
		String fileNameCandidate = initialFileName;
		for (int attempt = 1; attempt <= MAX_INVALID_INPUT_ATTEMPTS; attempt++) {
			String value = sc.screadfromdisk(normalizeFileName(fileNameCandidate), process.getPcb());
			if (value != null) {
				return value;
			}

			System.out.println("[Interpreter] Process " + process.getProcessId()
					+ ": file not found for instruction '" + instruction + "' (attempt " + attempt + "/"
					+ MAX_INVALID_INPUT_ATTEMPTS + ").");

			if (attempt < MAX_INVALID_INPUT_ATTEMPTS) {
				fileNameCandidate = sc.getInput(process.getPcb());
			}
		}

		terminateProcessForRuntimeError(process,
				"too many missing-file retries for instruction '" + instruction + "'.");
		return null;
	}

	private void terminateProcessForInvalidInput(Process process, String instruction) {
		terminateProcessForRuntimeError(process,
				"too many invalid inputs for instruction '" + instruction + "'.");
	}

	private void terminateProcessForRuntimeError(Process process, String reason) {
		System.out.println("[Interpreter] Process " + process.getProcessId() + ": " + reason
				+ " Terminating process.");
		m.releaseOwnedResources(process);
		process.setRemainingTime(0);
	}
}