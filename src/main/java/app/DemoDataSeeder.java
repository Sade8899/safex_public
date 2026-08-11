package app;

import app.model.DatabaseHandler;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Creates a complete, fictional SafeX database for local demonstrations.
 *
 * This class intentionally uses reserved example.com addresses and synthetic
 * records. It must never be used with a production database.
 */
public final class DemoDataSeeder {
    private static final String DB_URL = "jdbc:sqlite:useraccounts.db";
    private static final String USERNAME = "alex.example";
    private static final String CLINIC_USERNAME = "example.health.clinic";
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    private DemoDataSeeder() {
    }

    public static void main(String[] args) throws Exception {
        DatabaseHandler.initialiseDatabase();
        Class.forName("org.sqlite.JDBC");

        LocalDate appointmentDate = LocalDate.now().plusDays(7);
        String formattedAppointmentDate = appointmentDate.format(DATE_FORMAT);
        String formattedToday = LocalDate.now().format(DATE_FORMAT);

        try (Connection connection = DriverManager.getConnection(DB_URL)) {
            connection.setAutoCommit(false);
            try {
                clearExistingData(connection);
                seedAccounts(connection);
                seedPrivacyAndPermissions(connection, formattedToday);
                seedHealthRecords(connection, formattedToday);
                seedClinicRecords(connection, formattedAppointmentDate);
                connection.commit();
            } catch (SQLException exception) {
                connection.rollback();
                throw exception;
            } finally {
                connection.setAutoCommit(true);
            }
        }

        System.out.println("Synthetic SafeX demo database created successfully.");
        System.out.println("Email delivery remains in safe mock mode unless explicitly configured otherwise.");
    }

    private static void clearExistingData(Connection connection) throws SQLException {
        String[] tables = {
                "data_access_log", "password_recovery_codes", "privacy_settings", "test_permissions",
                "treatment_permissions", "sti_tests", "treatment_plans", "appointments",
                "clinic_availability", "clinic_postcodes", "users", "clinics"
        };
        try (var statement = connection.createStatement()) {
            for (String table : tables) {
                statement.executeUpdate("DELETE FROM " + table);
            }
        }
    }

    private static void seedAccounts(Connection connection) throws SQLException {
        try (PreparedStatement user = connection.prepareStatement(
                "INSERT INTO users (username, password, email, address, email_verified) VALUES (?, ?, ?, ?, 1)");
             PreparedStatement clinic = connection.prepareStatement(
                     "INSERT INTO clinics (username, password, email, address, email_verified) VALUES (?, ?, ?, ?, 1)")) {
            user.setString(1, USERNAME);
            user.setString(2, "DemoPass123!");
            user.setString(3, "alex.example@example.com");
            user.setString(4, "1 Example Lane");
            user.executeUpdate();

            clinic.setString(1, CLINIC_USERNAME);
            clinic.setString(2, "ClinicDemo123!");
            clinic.setString(3, "clinic@example.com");
            clinic.setString(4, "Example Health Clinic, 1 Demo Square");
            clinic.executeUpdate();
        }
    }

    private static void seedPrivacyAndPermissions(Connection connection, String today) throws SQLException {
        try (PreparedStatement privacy = connection.prepareStatement(
                "INSERT INTO privacy_settings (username, allow_internal_staff, allow_analytics, "
                        + "allow_trusted_partners, data_retention, terms_accepted_date) VALUES (?, 1, 0, 0, ?, ?)");
             PreparedStatement tests = connection.prepareStatement(
                     "INSERT INTO test_permissions (username, allow_reminders, allow_share_with_doctor, "
                             + "reminder_interval_months) VALUES (?, 1, 1, 3)");
             PreparedStatement treatments = connection.prepareStatement(
                     "INSERT INTO treatment_permissions (username, allow_treatment_reminders, allow_clinic_access) "
                             + "VALUES (?, 1, 1)")) {
            privacy.setString(1, USERNAME);
            privacy.setString(2, "180 days");
            privacy.setString(3, today);
            privacy.executeUpdate();

            tests.setString(1, USERNAME);
            tests.executeUpdate();

            treatments.setString(1, USERNAME);
            treatments.executeUpdate();
        }
    }

    private static void seedHealthRecords(Connection connection, String today) throws SQLException {
        try (PreparedStatement tests = connection.prepareStatement(
                "INSERT INTO sti_tests (username, test_date, sti_type, result, notes) VALUES (?, ?, ?, ?, ?)");
             PreparedStatement treatments = connection.prepareStatement(
                     "INSERT INTO treatment_plans (username, medication_name, dose, frequency, "
                             + "quantity_remaining, low_stock_threshold, start_date, notes, active, source, patient_note) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 1, ?, ?)");
             PreparedStatement accessLog = connection.prepareStatement(
                     "INSERT INTO data_access_log (patient_username, accessor_username, accessor_type, "
                             + "access_type, access_timestamp, details) VALUES (?, ?, ?, ?, ?, ?)")) {
            tests.setString(1, USERNAME);
            tests.setString(2, today);
            tests.setString(3, "Example screening test");
            tests.setString(4, "Negative");
            tests.setString(5, "Synthetic demonstration record");
            tests.executeUpdate();

            insertTreatment(treatments, "Example daily treatment", "1 tablet", "Once daily", 18,
                    "Synthetic patient-entered record", "patient", null);
            insertTreatment(treatments, "Example clinic treatment", "1 tablet", "Once daily", 12,
                    "Synthetic clinic-issued record", "clinic", "Synthetic note to clinic");

            accessLog.setString(1, USERNAME);
            accessLog.setString(2, CLINIC_USERNAME);
            accessLog.setString(3, "CLINIC");
            accessLog.setString(4, "Treatment records");
            accessLog.setString(5, today + " 10:00:00");
            accessLog.setString(6, "Synthetic demonstration access");
            accessLog.executeUpdate();
        }
    }

    private static void insertTreatment(PreparedStatement statement, String name, String dose, String frequency,
            double quantity, String notes, String source, String patientNote) throws SQLException {
        statement.setString(1, USERNAME);
        statement.setString(2, name);
        statement.setString(3, dose);
        statement.setString(4, frequency);
        statement.setDouble(5, quantity);
        statement.setInt(6, 7);
        statement.setString(7, LocalDate.now().format(DATE_FORMAT));
        statement.setString(8, notes);
        statement.setString(9, source);
        statement.setString(10, patientNote);
        statement.executeUpdate();
    }

    private static void seedClinicRecords(Connection connection, String appointmentDate) throws SQLException {
        try (PreparedStatement postcode = connection.prepareStatement(
                "INSERT INTO clinic_postcodes (clinic_username, postcode_prefix) VALUES (?, ?) ");
             PreparedStatement availability = connection.prepareStatement(
                     "INSERT INTO clinic_availability (clinic_username, appointment_date, appointment_time) VALUES (?, ?, ?)");
             PreparedStatement appointment = connection.prepareStatement(
                     "INSERT INTO appointments (clinic_username, appointment_date, appointment_time, is_booked, "
                             + "patient_username, status) VALUES (?, ?, ?, ?, ?, ?)")) {
            postcode.setString(1, CLINIC_USERNAME);
            postcode.setString(2, "AA1");
            postcode.executeUpdate();
            postcode.setString(2, "AA2");
            postcode.executeUpdate();

            for (String time : new String[] { "09:00", "10:30", "14:00" }) {
                availability.setString(1, CLINIC_USERNAME);
                availability.setString(2, appointmentDate);
                availability.setString(3, time);
                availability.executeUpdate();
            }

            appointment.setString(1, CLINIC_USERNAME);
            appointment.setString(2, appointmentDate);
            appointment.setString(3, "09:00");
            appointment.setInt(4, 1);
            appointment.setString(5, USERNAME);
            appointment.setString(6, "booked");
            appointment.executeUpdate();
        }
    }
}
