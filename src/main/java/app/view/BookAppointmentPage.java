package app.view;

import app.AppController;
import app.model.ClinicAccount;
import app.service.ClinicService;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

public class BookAppointmentPage {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    @FXML
    private ComboBox<String> clinicSelector;
    @FXML
    private DatePicker datePicker;
    @FXML
    private VBox slotListContainer;

    private final ClinicService clinicService = new ClinicService();

    @FXML
    public void initialize() {
        clinicSelector.getItems().setAll(AppController.getClinicUsernames());
        if (!clinicSelector.getItems().isEmpty()) {
            clinicSelector.setValue(clinicSelector.getItems().get(0));
        }
        datePicker.setValue(LocalDate.now());
        loadSlots();

        clinicSelector.valueProperty().addListener((obs, old, newVal) -> loadSlots());
        datePicker.valueProperty().addListener((obs, old, newVal) -> loadSlots());
    }

    public void setPreselectedClinic(String clinicUsername) {
        if (clinicSelector.getItems().contains(clinicUsername)) {
            clinicSelector.setValue(clinicUsername);
        }
    }

    public void promptForLocationAndSort() {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Find Local Clinics");
        dialog.setHeaderText("Let's find the clinics closest to you.");
        dialog.setContentText("Please enter your postcode:");

        Optional<String> result = dialog.showAndWait();
        result.ifPresent(postcode -> {
            List<ClinicAccount> localClinics = clinicService.findClinicsNear(postcode);

            if (!localClinics.isEmpty()) {
                List<String> localUsernames = localClinics.stream()
                        .map(ClinicAccount::getUsername)
                        .collect(Collectors.toList());

                List<String> allUsernames = new ArrayList<>(AppController.getClinicUsernames());
                allUsernames.removeAll(localUsernames);

                List<String> sortedUsernames = new ArrayList<>(localUsernames);
                sortedUsernames.addAll(allUsernames);

                clinicSelector.getItems().setAll(sortedUsernames);
                clinicSelector.setValue(localUsernames.get(0));
            } else {
                Alert alert = new Alert(Alert.AlertType.INFORMATION);
                alert.setTitle("No Local Clinics");
                alert.setHeaderText(null);
                alert.setContentText(
                        "We couldn't find any specific partner clinics in your immediate area. Showing all available clinics.");
                alert.showAndWait();
            }
        });
    }

    private void loadSlots() {
        slotListContainer.getChildren().clear();

        String clinicUsername = clinicSelector.getValue();
        LocalDate date = datePicker.getValue();
        if (date == null || clinicUsername == null || clinicUsername.isBlank()) {
            return;
        }

        String dateStr = date.format(DATE_FMT);

        List<String> booked = AppController.getBookedTimesForDate(dateStr, clinicUsername);
        List<String> offered = AppController.getAvailableTimesForDate(dateStr, clinicUsername);

        // Fetch the patient's own appointments so we can show Cancel on their slots
        List<String[]> myAppointments = AppController.getMyAppointments();
        List<String> myBookedTimes = myAppointments.stream()
                .filter(a -> a[1].equals(dateStr) && "booked".equals(a[3]))
                .map(a -> a[2])
                .collect(Collectors.toList());

        String startTimeStr = AppController.getClinicWorkingStartTime(clinicUsername);
        String endTimeStr = AppController.getClinicWorkingEndTime(clinicUsername);
        LocalTime dynamicStart = LocalTime.parse(startTimeStr, TIME_FMT);
        LocalTime dynamicEnd = LocalTime.parse(endTimeStr, TIME_FMT);

        if (offered.isEmpty() && booked.isEmpty()) {
            LocalTime autoFillTemp = dynamicStart;
            while (!autoFillTemp.isAfter(dynamicEnd)) {
                offered.add(autoFillTemp.format(TIME_FMT));
                autoFillTemp = autoFillTemp.plusMinutes(30);
            }
        }

        LocalTime current = dynamicStart;
        while (!current.isAfter(dynamicEnd)) {
            String timeStr = current.format(TIME_FMT);
            boolean isMyBooking = myBookedTimes.contains(timeStr);
            boolean isBooked = booked.contains(timeStr);
            boolean isPast = date.isEqual(LocalDate.now()) && current.isBefore(LocalTime.now());
            boolean isOffered = offered.contains(timeStr);

            if (isMyBooking) {
                // Patient's own booking — show Cancel button
                final String finalTime = timeStr;
                final String finalDate = dateStr;
                final String finalClinic = clinicUsername;
                slotListContainer.getChildren().add(loadSlotRow(
                        timeStr, "My Booking", "slot-status-booked", "Cancel",
                        () -> handleCancel(finalClinic, finalDate, finalTime), "secondary-button"));
            } else if (isBooked) {
                slotListContainer.getChildren().add(loadSlotRow(
                        timeStr, "Booked", "slot-status-booked", null, null, "primary-button"));
            } else if (isPast) {
                slotListContainer.getChildren().add(loadSlotRow(
                        timeStr, "Past", "slot-status-past", null, null, "primary-button"));
            } else if (isOffered) {
                final String finalTime = timeStr;
                final String finalDate = dateStr;
                final String finalClinic = clinicUsername;
                slotListContainer.getChildren().add(loadSlotRow(
                        timeStr, "Available", "slot-status-available", "Book",
                        () -> handleBook(finalClinic, finalDate, finalTime), "primary-button"));
            } else {
                slotListContainer.getChildren().add(loadSlotRow(
                        timeStr, "Not Offered", "slot-status-closed", null, null, "primary-button"));
            }

            current = current.plusMinutes(30);
        }
    }

    private Parent loadSlotRow(String time, String status, String statusStyleClass,
            String actionLabel, Runnable action, String actionStyleClass) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/scenes/ScheduleSlotRow.fxml"));
            Parent row = loader.load();
            ScheduleSlotRowController controller = loader.getController();
            controller.configure(time, status, statusStyleClass, actionLabel, action, actionStyleClass);
            return row;
        } catch (IOException e) {
            throw new RuntimeException("Could not load appointment slot row", e);
        }
    }

    private void handleCancel(String clinicUsername, String date, String time) {
        // Look up the appointment id from the patient's appointments
        List<String[]> myAppointments = AppController.getMyAppointments();
        Optional<String[]> match = myAppointments.stream()
                .filter(a -> a[1].equals(date) && a[2].equals(time) && "booked".equals(a[3]))
                .findFirst();

        if (match.isEmpty()) {
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setHeaderText("Appointment Not Found");
            alert.setContentText("We couldn't find this appointment to cancel. It may have already been cancelled.");
            alert.showAndWait();
            loadSlots();
            return;
        }

        int appointmentId = Integer.parseInt(match.get()[0]);

        if (AppController.cancelAppointment(appointmentId)) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setHeaderText("Appointment Cancelled");
            alert.setContentText("Your appointment with " + clinicUsername + " on " + date + " at " + time
                    + " has been cancelled.");
            alert.showAndWait();
            loadSlots();
        } else {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setHeaderText("Cancellation Failed");
            alert.setContentText("We couldn't cancel this appointment. Please try again.");
            alert.showAndWait();
            loadSlots();
        }
    }

    private void handleBook(String clinicUsername, String date, String time) {
        if (AppController.bookAppointment(clinicUsername, date, time)) {
            Alert alert = new Alert(Alert.AlertType.INFORMATION);
            alert.setHeaderText("Appointment Booked");
            alert.setContentText(
                    "Your appointment with " + clinicUsername + " has been booked for " + date + " at " + time + ".");
            alert.showAndWait();
            loadSlots();
        } else {
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setHeaderText("Slot Unavailable");
            alert.setContentText(
                    "This slot is not currently offered, or it was just taken. Please choose another time.");
            alert.showAndWait();
            loadSlots();
        }
    }

    @FXML
    private void handleBack() {
        AppController.goToHomeDashboard();
    }
}
