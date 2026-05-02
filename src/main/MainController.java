package main;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Paint;
import javafx.stage.Modality;
import javafx.stage.Window;
import javafx.util.Duration;
import viewModels.MemoryRow;
import viewModels.PcbRow;
import viewModels.QueueProcessView;
import viewModels.SimulationSnapshot;

public class MainController {
	@FXML private Label clockLabel;
	@FXML private Label algLabel;
	@FXML private Label quantumLabel;
	@FXML private Label statusLabel;
	@FXML private Button startButton;
	@FXML private Button pauseButton;
	@FXML private Button stepButton;
	@FXML private Button resetButton;
	
	@FXML private VBox readyQueueBox;
	@FXML private VBox blockedQueueBox;
	@FXML private VBox finishedQueueBox;
	
	@FXML private Label curProcessLabel;
	@FXML private Label curProcessStateLabel;
	@FXML private Label curProgramCounterLabel;
	@FXML private Label curInstructionLabel;
	
	@FXML private ScrollPane eventLogScrollPane;
	@FXML private VBox eventLogBox;
	
	@FXML private Label fileStatusLabel;
	@FXML private Label fileOwnerLabel;
	@FXML private Label fileWaitQueueLabel;
	@FXML private Label userInputStatusLabel;
	@FXML private Label userInputOwnerLabel;
	@FXML private Label userInputWaitQueueLabel;
	@FXML private Label userOutputStatusLabel;
	@FXML private Label userOutputOwnerLabel;
	@FXML private Label userOutputWaitQueueLabel;
	@FXML private Label diskProcessesLabel;
	@FXML private Label lastSwapEventLabel;
	
	@FXML private TableView<MemoryRow> memoryTableView;
	@FXML private TableColumn<MemoryRow, String> addressColumn;
	@FXML private TableColumn<MemoryRow, String> keyColumn;
	@FXML private TableColumn<MemoryRow, String> valueColumn;
	@FXML private TableColumn<MemoryRow, String> processIdColumn;
	@FXML private TableColumn<MemoryRow, String> typeColumn;
	
	@FXML private TableView<PcbRow> pcbTableView;
	@FXML private TableColumn<PcbRow, String> pcbProcessIdColumn;
	@FXML private TableColumn<PcbRow, String> stateColumn;
	@FXML private TableColumn<PcbRow, Integer> pcColumn;
	@FXML private TableColumn<PcbRow, String> inMemoryColumn;
	@FXML private TableColumn<PcbRow, String> arrivalColumn;
	
	private SimulationEngine engine;
	private Timeline timeline;
	private Timeline uiRenderTimeline;
	private Timeline uiEventLogTimeline;
	private final AtomicBoolean stepInProgress = new AtomicBoolean(false);
	private volatile SimulationSnapshot pendingSnapshot;
	private final BlockingQueue<String> pendingEventLogEntries = new LinkedBlockingQueue<>();
	private int queuedEventLogCount;
	private volatile boolean autoRunning;
	
	private static final String DEFAULT_ALGORITHM = "Round Robin";
	private static final int DEFAULT_QUANTUM = 2;
	
	private String[] algorithms = { "Round Robin", "HRRN", "MLFQ" };
	private static final int TIME_BETWEEN_CLOCKS_SEC = 5;
	
	@FXML
	public void initialize() {
		// Render Memory Table Row Columns
	    addressColumn.setCellValueFactory(new PropertyValueFactory<>("address"));
	    keyColumn.setCellValueFactory(new PropertyValueFactory<>("key"));
	    valueColumn.setCellValueFactory(new PropertyValueFactory<>("value"));
	    processIdColumn.setCellValueFactory(new PropertyValueFactory<>("processId"));
	    typeColumn.setCellValueFactory(new PropertyValueFactory<>("type"));
	    
	    // Render PCB Table Row Columns
	    pcbProcessIdColumn.setCellValueFactory(new PropertyValueFactory<>("processId"));
	    stateColumn.setCellValueFactory(new PropertyValueFactory<>("state"));
	    pcColumn.setCellValueFactory(new PropertyValueFactory<>("programCounter"));
	    inMemoryColumn.setCellValueFactory(new PropertyValueFactory<>("inMemory"));
	    arrivalColumn.setCellValueFactory(new PropertyValueFactory<>("arrival"));
		
	    initializeSimulation(showStartupDialogue());
	}

	private void initializeSimulation(StartupConfiguration startupConfiguration) {
		pendingSnapshot = null;
		pendingEventLogEntries.clear();
		queuedEventLogCount = 0;
		eventLogBox.getChildren().clear();

		engine = new SimulationEngine(startupConfiguration.algorithm, startupConfiguration.quantum);
		engine.initialize();
		engine.setInputProvider(this::showProcessInputDialog);
		engine.setSnapshotListener(snapshot -> {
			pendingSnapshot = snapshot;
			queueEventLogEntries(snapshot);
		});
		startUiRenderLoop();
		startUiEventLogLoop();
		queueEventLogEntries(engine.getSnapshot());
		autoRunning = false;
		render(engine.getSnapshot());
	}
	
	private void startUiRenderLoop() {
		if (uiRenderTimeline != null) {
			uiRenderTimeline.stop();
		}

		uiRenderTimeline = new Timeline(new KeyFrame(Duration.millis(100), ev -> {
			SimulationSnapshot snapshot = pendingSnapshot;
			if (snapshot != null) {
				pendingSnapshot = null;
				render(snapshot);
			}
		}));

		uiRenderTimeline.setCycleCount(Animation.INDEFINITE);
		uiRenderTimeline.play();
	}
	
	private void startUiEventLogLoop() {
		if (uiEventLogTimeline != null) {
			uiEventLogTimeline.stop();
		}

		uiEventLogTimeline = new Timeline(new KeyFrame(Duration.millis(SimulationEngine.EVENT_LOG_DELAY_MS), ev -> {
			String nextLog = pendingEventLogEntries.poll();
			if (nextLog != null) {
				appendEventLogEntry(nextLog);
			}
		}));

		uiEventLogTimeline.setCycleCount(Animation.INDEFINITE);
		uiEventLogTimeline.play();
	}
	
	// Action methods
	public void onStart(ActionEvent e) {
		if (timeline != null) {
		    timeline.stop();
		}
		autoRunning = true;
		engine.start();
		updateButtonStates(engine.getSnapshot());
		
		timeline = new Timeline(
	        new KeyFrame(Duration.seconds(TIME_BETWEEN_CLOCKS_SEC), ev -> {

	        	if (engine.isFinished()) {
	        		autoRunning = false;
					timeline.stop();
				} else if (!stepInProgress.get() && !engine.isWaitingForConsoleInput()) {
					runStepAsync();
				}

	        })
		);

	    timeline.setCycleCount(Animation.INDEFINITE);
	    timeline.play();
	}
	
	public void onPause(ActionEvent e) {
		if (timeline != null)
	        timeline.stop();
		autoRunning = false;
		engine.pause();
		
		render(engine.getSnapshot());
	}
	
	public void onStep(ActionEvent e) {
		if (!stepInProgress.get() && !engine.isWaitingForConsoleInput()) {
			runStepAsync();
		}
	}
	
	public void onReset(ActionEvent e) {
		if (timeline != null)
	        timeline.stop();
		autoRunning = false;
		
	    pendingSnapshot = null;
	    pendingEventLogEntries.clear();
		queuedEventLogCount = 0;
		eventLogBox.getChildren().clear();
		engine.reset();
	    render(engine.getSnapshot());
	    queueEventLogEntries(engine.getSnapshot());
	}
	
	private void runStepAsync() {
		if (!stepInProgress.compareAndSet(false, true)) {
			return;
		}

		Thread worker = new Thread(() -> {
			try {
				engine.step();
			} finally {
				stepInProgress.set(false);
				if (engine.isFinished() && timeline != null) {
					autoRunning = false;
					Platform.runLater(() -> timeline.stop());
				}
				Platform.runLater(() -> updateButtonStates(engine.getSnapshot()));
			}
		}, "simulation-step-worker");
		worker.setDaemon(true);
		worker.start();
	}
	
	private void render (SimulationSnapshot s) {
		// Render Top bar data
		setClockLabel(s.clock);
		setAlgLabel(s.algorithm);
		setQuantumLabel("HRRN".equals(s.algorithm) ? "-" : s.quantum + "");
		setStatusLabel(buildStatusMessage(s));
		
		updateButtonStates(s);
		
		readyQueueBox.getChildren().clear();
		blockedQueueBox.getChildren().clear();
		finishedQueueBox.getChildren().clear();
		
		// Render Queues data
		for (QueueProcessView p : s.readyQueue) {
			addProcessRow(readyQueueBox, p.processId, p.pc);
		}
		
		for (QueueProcessView p : s.blockedQueue) {
			addProcessRow(blockedQueueBox, p.processId, p.pc);
		}
		
		for (QueueProcessView p : s.finishedQueue) {
			addProcessRow(finishedQueueBox, p.processId, p.pc);
		}
			    
		// Render cur process card data
	    setCurProcessLabel(s.currentProcessId);
	    setCurProcessStateLabel(s.currentProcessState);
	    setCurProgramCounterLabel(s.currentProgramCounter);
	    setCurInstructionLabel(s.currentInstruction);
			    
	    // Render Hardware & Mutex data
	    setFileStatusLabel(s.fileLocked);
	    setFileOwnerLabel(s.fileOwner);
	    setFileWaitQueueLabel(s.fileWaitQueue);
	    
	    setUserInputStatusLabel(s.userInputLocked);
	    setUserInputOwnerLabel(s.userInputOwner);
	    setUserInputWaitQueueLabel(s.userInputWaitQueue);
	    
	    setUserOutputStatusLabel(s.userOutputLocked);
	    setUserOutputOwnerLabel(s.userOutputOwner);
	    setUserOutputWaitQueueLabel(s.userOutputWaitQueue);
	    
	    setDiskProcessesLabel(s.onDiskProcesses);
	    setLastSwapEventLabel(s.lastSwapEvent);
			    
	    // Render Memory Table data
	    ObservableList<MemoryRow> memoryRows = FXCollections.observableArrayList(s.memoryRows);
	    memoryTableView.setItems(memoryRows);
			    
	    // Render PCB Table data
	    ObservableList<PcbRow> pcbRows = FXCollections.observableArrayList(s.pcbRows);
	    pcbTableView.setItems(pcbRows);
	}
	
	// Top Bar
	private void setClockLabel(int clock) {
		String formattedClock = String.format("%04d", clock);
		clockLabel.setText("CLOCK: " + formattedClock);
	}
	
	private void setAlgLabel(String algorithm) {
		algLabel.setText(algorithm);
	}
	
	private void setQuantumLabel(String quantum) {
		quantumLabel.setText(quantum);
	}
	
	private void setStatusLabel(String status) {
	    statusLabel.setText(status);

	    String baseStyle =
	            "-fx-font-weight: bold;" +
	            "-fx-font-size: 13px;" +
	            "-fx-background-radius: 8;" +
	            "-fx-border-radius: 8;" +
	            "-fx-padding: 6 12 6 12;" +
	            "-fx-border-width: 1;";

	    if (status.startsWith("Simulation Completed")) {

	        statusLabel.setStyle(baseStyle +
	                "-fx-background-color: #DBEAFE;" +
	                "-fx-text-fill: #1D4ED8;" +
	                "-fx-border-color: #60A5FA;");

	    } else if (status.startsWith("Waiting for input")) {

	        statusLabel.setStyle(baseStyle +
	                "-fx-background-color: #FEE2E2;" +
	                "-fx-text-fill: #991B1B;" +
	                "-fx-border-color: #F87171;");

	    } else if (status.startsWith("Executing one simulation step")) {

	        statusLabel.setStyle(baseStyle +
	                "-fx-background-color: #EDE9FE;" +
	                "-fx-text-fill: #5B21B6;" +
	                "-fx-border-color: #A78BFA;");

	    } else if (status.startsWith("Auto-running")) {

	        statusLabel.setStyle(baseStyle +
	                "-fx-background-color: #DCFCE7;" +
	                "-fx-text-fill: #166534;" +
	                "-fx-border-color: #4ADE80;");

	    } else if (status.startsWith("Simulation running")) {

	        statusLabel.setStyle(baseStyle +
	                "-fx-background-color: #D1FAE5;" +
	                "-fx-text-fill: #065F46;" +
	                "-fx-border-color: #34D399;");

	    } else if (status.startsWith("Paused at")) {

	        statusLabel.setStyle(baseStyle +
	                "-fx-background-color: #FEF3C7;" +
	                "-fx-text-fill: #92400E;" +
	                "-fx-border-color: #FBBF24;");

	    } else if (status.startsWith("Simulation paused")) {

	        statusLabel.setStyle(baseStyle +
	                "-fx-background-color: #E5E7EB;" +
	                "-fx-text-fill: #374151;" +
	                "-fx-border-color: #9CA3AF;");

	    } else {

	        statusLabel.setStyle(baseStyle +
	                "-fx-background-color: #F3F4F6;" +
	                "-fx-text-fill: #111827;" +
	                "-fx-border-color: #D1D5DB;");
	    }
	}
	
	private String buildStatusMessage(SimulationSnapshot s) {
		if (s.finished) {
			return "Simulation Completed!";
		}

		if (engine.isWaitingForConsoleInput()) {
			String process = (s.currentProcessId == null || s.currentProcessId.isBlank() || "None".equals(s.currentProcessId))
					? "a process"
					: s.currentProcessId;
			return "Waiting for input from " + process + ".";
		}

		if (stepInProgress.get()) {
			return "Executing one simulation step...";
		}

		if (autoRunning && s.running) {
			if (s.currentProcessId != null && !s.currentProcessId.isBlank() && !"None".equals(s.currentProcessId)) {
				return "Auto-running: " + s.currentProcessId + " executing " + s.currentInstruction;
			}
			return "Auto-running: CPU idle, waiting for next ready process.";
		}

		if (s.running) {
			if (s.currentProcessId != null && !s.currentProcessId.isBlank() && !"None".equals(s.currentProcessId)) {
				return "Simulation running: " + s.currentProcessId + " executing " + s.currentInstruction;
			}
			return "Simulation running: CPU idle.";
		}

		if (s.currentProcessId != null && !s.currentProcessId.isBlank() && !"None".equals(s.currentProcessId)) {
			return "Paused at " + s.currentProcessId + " (PC " + s.currentProgramCounter + ")";
		}

		return "Simulation paused.";
	}
	
	// Left bar
	private void addProcessRow(VBox targetBox, String processName, int pc) {
	    try {
	        FXMLLoader loader = new FXMLLoader(getClass().getResource("/view/ProcessRow.fxml"));
	        Parent row = loader.load();
	        
	        ProcessRowController processRowController = loader.getController();
	        
	        String id = targetBox.getId();
	        
	        if (id.equals("readyQueueBox")) {
	        	processRowController.setData(processName, pc);
	        } else if (id.equals("blockedQueueBox")) {
	        	processRowController.setData(processName, pc);
	        	processRowController.setStyle("#FFEDD4", "#FFB86A", "#9F2D00");
	        } else {
	        	processRowController.setData(processName, -1);
	        	processRowController.setStyle("#E2E8F0", "#CAD5E2", "#62748E");
	        }
	        
	        targetBox.getChildren().add(row);
	    } catch (IOException e) {
	        e.printStackTrace();
	    }
	}
	
	
	// Center
	private void setCurProcessLabel(String curProcess) {
		curProcessLabel.setText(curProcess);
	}
	
	private void setCurProcessStateLabel(String state) {
		curProcessStateLabel.setText(state);
	}
	
	private void setCurProgramCounterLabel(int pc) {
		String formattedNumber = String.format("%04d", pc);
		curProgramCounterLabel.setText(formattedNumber);
	}
	
	private void setCurInstructionLabel(String instruction) {
		curInstructionLabel.setText(instruction);
	}
	
	private void addLog(String log) {
		int nextNumber = eventLogBox.getChildren().size();
		String formattedNumber = String.format("%04d", nextNumber);
		
		Label logLabel = new Label("[" + formattedNumber + "]  " + log);
	    logLabel.getStyleClass().add("event-log-label");
	    logLabel.setWrapText(true);
	    logLabel.setWrapText(true);
		logLabel.setMaxWidth(Double.MAX_VALUE);
		logLabel.setMinHeight(Label.USE_PREF_SIZE);
		logLabel.prefWidthProperty().bind(eventLogBox.widthProperty().subtract(24));
	    
	    eventLogBox.getChildren().add(logLabel);
	    
	    Platform.runLater(() -> eventLogScrollPane.setVvalue(1.0));
	}
	
	private synchronized void queueEventLogEntries(SimulationSnapshot snapshot) {
		if (snapshot == null || snapshot.eventLog == null) {
			return;
		}

		if (snapshot.eventLog.size() < queuedEventLogCount) {
			pendingEventLogEntries.clear();
			queuedEventLogCount = 0;
		}

		for (int i = queuedEventLogCount; i < snapshot.eventLog.size(); i++) {
			pendingEventLogEntries.offer(snapshot.eventLog.get(i));
		}

		queuedEventLogCount = snapshot.eventLog.size();
	}

	private void appendEventLogEntry(String log) {
		addLog(log);
	}
	
	// Right Bar
	private void setFileStatusLabel(boolean locked) {
		if (locked) {
			fileStatusLabel.setText("LOCKED");
			fileStatusLabel.setTextFill(Paint.valueOf("#E7000B"));
		} else {
			fileStatusLabel.setText("FREE");
			fileStatusLabel.setTextFill(Paint.valueOf("#00A63E"));
		}
	}
	
	private void setFileOwnerLabel(String owner) {
		if (owner.isBlank()) {
			fileOwnerLabel.setText("None");
			fileOwnerLabel.setStyle("-fx-text-fill: #90a1b9; -fx-font-style: italic; -fx-font-size: 12px;");
		} else {
			fileOwnerLabel.setText(owner);
			fileOwnerLabel.setStyle("-fx-text-fill: #1d293d; -fx-font-weight: bold; -fx-font-size: 12px;");
		}
	}
	
	private void setFileWaitQueueLabel(List<String> waitQueueList) {
		String waitQueueString = "";
		for (int i = 0; i < waitQueueList.size(); i++) {
			String separatorString = (i == waitQueueList.size()-1)? "" : ", ";
			waitQueueString += waitQueueList.get(i) + separatorString;
		}
		
		if (waitQueueList.isEmpty()) {
			fileWaitQueueLabel.setText("None");
		} else {
			fileWaitQueueLabel.setText(waitQueueString);
		}
	}
	
	private void setUserInputStatusLabel(boolean locked) {
		if (locked) {
			userInputStatusLabel.setText("LOCKED");
			userInputStatusLabel.setTextFill(Paint.valueOf("#E7000B"));
		} else {
			userInputStatusLabel.setText("FREE");
			userInputStatusLabel.setTextFill(Paint.valueOf("#00A63E"));
		}
	}
	
	private void setUserInputOwnerLabel(String owner) {
		if (owner.isBlank()) {
			userInputOwnerLabel.setText("None");
			userInputOwnerLabel.setStyle("-fx-text-fill: #90a1b9; -fx-font-style: italic; -fx-font-size: 12px;");
		} else {
			userInputOwnerLabel.setText(owner);
			userInputOwnerLabel.setStyle("-fx-text-fill: #1d293d; -fx-font-weight: bold; -fx-font-size: 12px;");
		}
	}
	
	private void setUserInputWaitQueueLabel(List<String> waitQueueList) {
		String waitQueueString = "";
		for (int i = 0; i < waitQueueList.size(); i++) {
			String separatorString = (i == waitQueueList.size()-1)? "" : ", ";
			waitQueueString += waitQueueList.get(i) + separatorString;
		}
		
		if (waitQueueList.isEmpty()) {
			userInputWaitQueueLabel.setText("None");
		} else {
			userInputWaitQueueLabel.setText(waitQueueString);
		}
	}
	
	private void setUserOutputStatusLabel(boolean locked) {
		if (locked) {
			userOutputStatusLabel.setText("LOCKED");
			userOutputStatusLabel.setTextFill(Paint.valueOf("#E7000B"));
		} else {
			userOutputStatusLabel.setText("FREE");
			userOutputStatusLabel.setTextFill(Paint.valueOf("#00A63E"));
		}
	}
	
	private void setUserOutputOwnerLabel(String owner) {
		if (owner.isBlank()) {
			userOutputOwnerLabel.setText("None");
			userOutputOwnerLabel.setStyle("-fx-text-fill: #90a1b9; -fx-font-style: italic; -fx-font-size: 12px;");
		} else {
			userOutputOwnerLabel.setText(owner);
			userOutputOwnerLabel.setStyle("-fx-text-fill: #1d293d; -fx-font-weight: bold; -fx-font-size: 12px;");
		}
	}
	
	private void setUserOutputWaitQueueLabel(List<String> waitQueueList) {
		String waitQueueString = "";
		for (int i = 0; i < waitQueueList.size(); i++) {
			String separatorString = (i == waitQueueList.size()-1)? "" : ", ";
			waitQueueString += waitQueueList.get(i) + separatorString;
		}
		
		if (waitQueueList.isEmpty()) {
			userOutputWaitQueueLabel.setText("None");
		} else {
			userOutputWaitQueueLabel.setText(waitQueueString);
		}
	}
	
	private void setDiskProcessesLabel(List<String> diskProcessesList) {
		String diskProcessesString = "";
		for (int i = 0; i < diskProcessesList.size(); i++) {
			String separatorString = (i == diskProcessesList.size()-1)? "" : ", ";
			diskProcessesString += diskProcessesList.get(i) + separatorString;
		}
		
		if (diskProcessesList.isEmpty()) {
			diskProcessesLabel.setText(" - ");
		} else {
			diskProcessesLabel.setText(diskProcessesString);
		}
	}
	
	private void setLastSwapEventLabel(String event) {
		lastSwapEventLabel.setText(event);
	}
	
	private StartupConfiguration showStartupDialogue() {
		Dialog<StartupConfiguration> dialog = new Dialog<>();
		dialog.setTitle("SimOS Startup");
		dialog.setHeaderText("Choose the initial scheduler settings.");
		dialog.setResizable(true);

		Window owner = statusLabel.getScene() == null ? null : statusLabel.getScene().getWindow();
		if (owner != null) {
			dialog.initOwner(owner);
			dialog.initModality(Modality.WINDOW_MODAL);
		}

		DialogPane dialogPane = dialog.getDialogPane();
		dialogPane.getStylesheets().add(getClass().getResource("/view/style.css").toExternalForm());
		dialogPane.getStyleClass().add("simos-dialog-pane");
		dialogPane.setPrefWidth(460);

		Label titleLabel = new Label("Configure the simulation before it starts.");
		titleLabel.getStyleClass().add("simos-dialog-title");

		Label algorithmLabel = new Label("Scheduler algorithm");
		ComboBox<String> algorithmBox = new ComboBox<>(FXCollections.observableArrayList(algorithms));
		algorithmBox.getSelectionModel().select(DEFAULT_ALGORITHM);
		algorithmBox.setMaxWidth(Double.MAX_VALUE);
		algorithmBox.getStyleClass().add("simos-dialog-input");

		Label quantumLabel = new Label("Quantum");
		TextField quantumField = new TextField(String.valueOf(DEFAULT_QUANTUM));
		quantumField.setPromptText("Example: 2");
		quantumField.setMaxWidth(Double.MAX_VALUE);
		quantumField.getStyleClass().add("simos-dialog-input");

		Label helperLabel = new Label("Quantum is only used by Round Robin and MLFQ.");
		helperLabel.getStyleClass().add("simos-dialog-note");

		VBox content = new VBox(10);
		content.getStyleClass().add("simos-dialog-content");
		content.getChildren().addAll(titleLabel, algorithmLabel, algorithmBox, quantumLabel, quantumField,
				helperLabel);

		dialogPane.setContent(content);
		dialogPane.getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);

		dialog.setResultConverter(buttonType -> {
			if (buttonType != ButtonType.OK) {
				return null;
			}

			String selectedAlgorithm = algorithmBox.getValue();
			if (selectedAlgorithm == null || selectedAlgorithm.isBlank()) {
				selectedAlgorithm = DEFAULT_ALGORITHM;
			}

			return new StartupConfiguration(selectedAlgorithm, parseQuantum(quantumField.getText()));
		});

		Optional<StartupConfiguration> result = dialog.showAndWait();
		return result.orElseGet(() -> new StartupConfiguration(DEFAULT_ALGORITHM, DEFAULT_QUANTUM));
	}

	private String showProcessInputDialog(models.PCB pcb) {
		if (!Platform.isFxApplicationThread()) {
			CountDownLatch latch = new CountDownLatch(1);
			AtomicReference<String> inputResult = new AtomicReference<>("");
			AtomicReference<RuntimeException> errorResult = new AtomicReference<>(null);

			Platform.runLater(() -> {
				try {
					inputResult.set(showProcessInputDialog(pcb));
				} catch (RuntimeException ex) {
					errorResult.set(ex);
				} finally {
					latch.countDown();
				}
			});

			awaitLatch(latch);
			if (errorResult.get() != null) {
				throw errorResult.get();
			}
			return inputResult.get();
		}

		Dialog<String> dialog = new Dialog<>();
		dialog.setTitle("Process Input");
		dialog.setHeaderText("Process P" + pcb.getProcessId() + " is requesting input.");
		dialog.setResizable(true);

		Window owner = statusLabel.getScene() == null ? null : statusLabel.getScene().getWindow();
		if (owner != null) {
			dialog.initOwner(owner);
			dialog.initModality(Modality.WINDOW_MODAL);
		}

		DialogPane dialogPane = dialog.getDialogPane();
		dialogPane.getStylesheets().add(getClass().getResource("/view/style.css").toExternalForm());
		dialogPane.getStyleClass().add("simos-dialog-pane");
		dialogPane.setPrefWidth(480);

		Label titleLabel = new Label("Provide the requested input for the running process.");
		titleLabel.getStyleClass().add("simos-dialog-title");

		Label processLabel = new Label("Requested by P" + pcb.getProcessId());
		processLabel.getStyleClass().add("simos-dialog-chip");

		TextField inputField = new TextField();
		inputField.setPromptText("Type the value to pass to the process");
		inputField.setMaxWidth(Double.MAX_VALUE);
		inputField.getStyleClass().add("simos-dialog-input");

		VBox content = new VBox(10);
		content.getStyleClass().add("simos-dialog-content");
		content.getChildren().addAll(titleLabel, processLabel, inputField);

		dialogPane.setContent(content);
		dialogPane.getButtonTypes().setAll(ButtonType.OK);
		dialog.setResultConverter(buttonType -> buttonType == ButtonType.OK ? inputField.getText() : null);
		dialog.setOnShown(event -> inputField.requestFocus());

		return dialog.showAndWait().orElse("");
	}

	private int parseQuantum(String rawQuantum) {
		if (rawQuantum == null) {
			return DEFAULT_QUANTUM;
		}

		try {
			return Math.max(1, Integer.parseInt(rawQuantum.trim()));
		} catch (NumberFormatException ex) {
			return DEFAULT_QUANTUM;
		}
	}

	private void awaitLatch(CountDownLatch latch) {
		boolean interrupted = false;
		while (true) {
			try {
				latch.await();
				break;
			} catch (InterruptedException ex) {
				interrupted = true;
				break;
			}
		}

		if (interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	private static final class StartupConfiguration {
		private final String algorithm;
		private final int quantum;

		private StartupConfiguration(String algorithm, int quantum) {
			this.algorithm = algorithm;
			this.quantum = quantum;
		}
	}
	
	private void updateButtonStates(SimulationSnapshot s) {
		if (s.finished) {
			startButton.setDisable(true);
			pauseButton.setDisable(true);
			stepButton.setDisable(true);
			resetButton.setDisable(false);
			return;
		}

		if (engine.isWaitingForConsoleInput()) {
			startButton.setDisable(true);
			pauseButton.setDisable(true);
			stepButton.setDisable(true);
			resetButton.setDisable(true);
			return;
		}

		if (autoRunning) {
			startButton.setDisable(true);
			pauseButton.setDisable(false);
			stepButton.setDisable(true);
			resetButton.setDisable(false);
			return;
		}

		startButton.setDisable(false);
		pauseButton.setDisable(true);
		stepButton.setDisable(false);
		resetButton.setDisable(false);
	}
}
