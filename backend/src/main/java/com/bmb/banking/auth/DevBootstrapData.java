package com.bmb.banking.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.List;

@Component
@Profile("!prod")
public class DevBootstrapData implements org.springframework.boot.ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DevBootstrapData.class);
    private static final char[] PASSWORD_CHARS =
            "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%".toCharArray();
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final String configuredPassword;

    public DevBootstrapData(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            @Value("${BMB_BOOTSTRAP_PASSWORD:}") String configuredPassword) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.configuredPassword = configuredPassword;
    }

    @Override
    public void run(org.springframework.boot.ApplicationArguments args) {
        seedBranches();
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM app_users", Integer.class);
        if (count != null && count > 0) {
            return;
        }

        String password = configuredPassword.isBlank() ? generatePassword() : configuredPassword;
        String passwordHash = passwordEncoder.encode(password);
        seedStaff(passwordHash);
        seedCustomers(passwordHash);
        if (configuredPassword.isBlank()) {
            log.warn("Development accounts were seeded. Shared temporary password: {}", password);
        } else {
            log.warn("Development accounts were seeded using BMB_BOOTSTRAP_PASSWORD; the configured secret was not logged.");
        }
        log.warn("Use these accounts only for local development.");
    }

    private void seedBranches() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM branches", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        List<String[]> branches = List.of(
                new String[]{"BR01", "Mumbai Central", "Mumbai", "MUM-C"},
                new String[]{"BR02", "Delhi Connaught", "Delhi", "DEL-C"},
                new String[]{"BR03", "Bengaluru MG Road", "Bengaluru", "BLR-MG"},
                new String[]{"BR04", "Hyderabad Banjara", "Hyderabad", "HYD-B"},
                new String[]{"BR05", "Chennai T Nagar", "Chennai", "CHN-TN"},
                new String[]{"BR06", "Pune FC Road", "Pune", "PUN-FC"},
                new String[]{"BR07", "Kolkata Park Street", "Kolkata", "KOL-PS"},
                new String[]{"BR08", "Ahmedabad CG Road", "Ahmedabad", "AMD-CG"},
                new String[]{"BR09", "Jaipur MI Road", "Jaipur", "JAI-MI"},
                new String[]{"BR10", "Chandigarh Sector 17", "Chandigarh", "CHD-17"});
        for (String[] branch : branches) {
            jdbc.update("INSERT INTO branches (branch_id, name, city, code) VALUES (?, ?, ?, ?)",
                    (Object[]) branch);
        }
    }

    private void seedStaff(String passwordHash) {
        insertUser("LDR001", "Aarav Malhotra", "aarav.malhotra@bmb.bank", "LEADER", null, passwordHash);
        insertUser("LDR002", "Priya Sharma", "priya.sharma@bmb.bank", "LEADER", null, passwordHash);
        insertUser("ADM001", "Rohan Kapoor", "rohan.kapoor@bmb.bank", "ADMIN_HEAD", null, passwordHash);
        insertUser("ADM002", "Sneha Patel", "sneha.patel@bmb.bank", "ADMIN_HEAD", null, passwordHash);
        insertUser("ADM003", "Vikram Singh", "vikram.singh@bmb.bank", "ADMIN_HEAD", null, passwordHash);
        insertUser("ADM004", "Ananya Reddy", "ananya.reddy@bmb.bank", "ADMIN_HEAD", null, passwordHash);
        insertUser("ADM005", "Karan Mehta", "karan.mehta@bmb.bank", "ADMIN_HEAD", null, passwordHash);
        insertUser("MGR001", "Neha Gupta", "neha.gupta@bmb.bank", "MANAGER", "BR01", passwordHash);
        insertUser("MGR002", "Arjun Nair", "arjun.nair@bmb.bank", "MANAGER", "BR03", passwordHash);
        insertUser("MGR003", "Meera Iyer", "meera.iyer@bmb.bank", "MANAGER", "BR05", passwordHash);
    }

    private void seedCustomers(String passwordHash) {
        String[] firstNames = {"Amit", "Rahul", "Suresh", "Rajesh", "Vikas", "Deepak", "Sanjay", "Anil", "Manoj", "Pankaj",
                "Sunita", "Kavita", "Pooja", "Nisha", "Ritu", "Anjali", "Divya", "Shreya", "Isha", "Tanya"};
        String[] lastNames = {"Sharma", "Patel", "Singh", "Reddy", "Nair", "Iyer", "Gupta", "Kapoor", "Mehta", "Joshi"};
        for (int i = 1; i <= 100; i++) {
            String id = "CUS%03d".formatted(i);
            String accountId = "ACC%04d".formatted(1000 + i);
            String first = firstNames[(i - 1) % firstNames.length];
            String last = lastNames[(i - 1) % lastNames.length];
            String branch = "BR%02d".formatted((i - 1) % 10 + 1);
            String status = i % 12 == 0 ? "INACTIVE" : "ACTIVE";
            insertUser(id, first + " " + last, (first + "." + last + i + "@mail.com").toLowerCase(),
                    "CUSTOMER", branch, passwordHash, status);
            long balance = 5000L + ((i * 7919L) % 450000L);
            jdbc.update("""
                    INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                    VALUES (?, ?, ?, ?, ?)
                    """, accountId, id, branch, balance, status);
        }
    }

    private void insertUser(String id, String name, String email, String role, String branchId, String passwordHash) {
        insertUser(id, name, email, role, branchId, passwordHash, "ACTIVE");
    }

    private void insertUser(
            String id, String name, String email, String role, String branchId, String passwordHash, String status) {
        jdbc.update("""
                INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, name, email, passwordHash, role, branchId, status);
    }

    private String generatePassword() {
        SecureRandom random = new SecureRandom();
        StringBuilder password = new StringBuilder(24);
        for (int i = 0; i < 24; i++) {
            password.append(PASSWORD_CHARS[random.nextInt(PASSWORD_CHARS.length)]);
        }
        return password.toString();
    }
}
