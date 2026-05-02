package models;

import java.io.Serializable;

public enum ProcessState implements Serializable {
	NEW, READY, RUNNING, WAITING, TERMINATED
}
