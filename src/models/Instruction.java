package models;

import java.io.Serializable;
import java.util.ArrayList;

public class Instruction implements Serializable {
	
	private String rawInstruction;
	
	public Instruction(String rawInstruction) {
		this.rawInstruction = rawInstruction;
	}
	
    public String getRawInstruction() { return rawInstruction; }
    public void setRawInstruction(String rawInstruction) { this.rawInstruction = rawInstruction; }
}
