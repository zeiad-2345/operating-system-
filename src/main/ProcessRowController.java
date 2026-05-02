package main;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;

public class ProcessRowController {
	@FXML private HBox processRoot;
	@FXML private Label processName;
	@FXML private Label pcCounter;
	
	public void setData(String processNameText, int pc) {
		processName.setText("⏺ " + processNameText);
		
		if (pc < 0) {
			pcCounter.setText("");
		} else {
			pcCounter.setText("PC:  " + pc);
		}
	}
	
	public void setStyle(String backgroundColor, String borderColor, String textColor) {
        processRoot.setStyle(
            "-fx-background-color: " + backgroundColor + ";" +
            "-fx-border-color: " + borderColor + ";" +
            "-fx-border-width: 1;" +
            "-fx-background-radius: 4;" +
            "-fx-border-radius: 4;" +
            "-fx-padding: 8;"
        );
        
        processName.setStyle("-fx-text-fill: " + textColor + ";");
        pcCounter.setStyle("-fx-text-fill: " + textColor + ";");
    }
}
