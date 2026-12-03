package com.bmb.banking.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
@Profile("!prod")
public class DevBootstrapData implements org.springframework.boot.ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DevBootstrapData.class);
    private static final List<String[]> CORE_BRANCHES = List.of(
            new String[]{"BR01", "Mumbai Central", "Mumbai", "MUM-C"},
            new String[]{"BR02", "Delhi Connaught", "Delhi", "DEL-C"},
            new String[]{"BR03", "Bengaluru MG Road", "Bengaluru", "BLR-MG"},
            new String[]{"BR04", "Hyderabad Banjara", "Hyderabad", "HYD-B"},
            new String[]{"BR05", "Chennai T Nagar", "Chennai", "CHN-TN"}
    );
    private static final String[] FIRST_NAMES = {
            "Amit", "Priya", "Rahul", "Sneha", "Vikram", "Ananya", "Rohan", "Kavita", "Aditya", "Pooja",
            "Siddharth", "Meera", "Karan", "Nisha", "Arjun", "Divya", "Varun", "Isha", "Nikhil", "Shreya"
    };
    private static final String[] LAST_NAMES = {
            "Sharma", "Patel", "Verma", "Nair", "Kulkarni", "Reddy", "Iyer", "Gupta", "Mehta", "Joshi"
    };

    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final String configuredPassword;
    private final boolean resetDemoPassword;

    public DevBootstrapData(
            JdbcTemplate jdbc,
            PasswordEncoder passwordEncoder,
            @Value("${BMB_BOOTSTRAP_PASSWORD:}") String configuredPassword,
            @Value("${BMB_RESET_DEMO_PASSWORD:false}") boolean resetDemoPassword) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.configuredPassword = configuredPassword;
        this.resetDemoPassword = resetDemoPassword;
    }

    @Override
    public void run(org.springframework.boot.ApplicationArguments args) {
        seedBranches();
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM app_users", Integer.class);
        boolean emptyUsers = count == null || count == 0;

        if (emptyUsers && configuredPassword.isBlank()) {
            throw new IllegalStateException(
                    "Set BMB_BOOTSTRAP_PASSWORD in the environment before first non-production startup.");
        }

        deactivateLegacySeededAccounts();

        if (!configuredPassword.isBlank()) {
            String passwordHash = passwordEncoder.encode(configuredPassword);
            ensureStaff(passwordHash);
            ensureHundredCustomers(passwordHash);
            if (resetDemoPassword) {
                resetDemoPassword(passwordHash);
            }
            if (emptyUsers) {
                log.warn("Development accounts (1 Manager, 3 IT, 100 Customers across 5 branches) were seeded using BMB_BOOTSTRAP_PASSWORD.");
            }
        } else {
            activateExistingSimulationCustomers();
            log.info("Existing users detected and BMB_BOOTSTRAP_PASSWORD not set; kept existing password hashes.");
        }
    }

    private void seedBranches() {
        for (String[] branch : CORE_BRANCHES) {
            Integer exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM branches WHERE branch_id = ?", Integer.class, branch[0]);
            if (exists == null || exists == 0) {
                jdbc.update("INSERT INTO branches (branch_id, name, city, code) VALUES (?, ?, ?, ?)",
                        (Object[]) branch);
            }
        }
    }

    private void ensureStaff(String passwordHash) {
        ensureUser("MGR001", "Neha Gupta", "manager@bmb.bank", "MANAGER", "BR01", passwordHash);
        ensureUser("IT001", "Arjun Mehta", "it1@bmb.bank", "IT", "BR01", passwordHash);
        ensureUser("IT002", "Priya Nair", "it2@bmb.bank", "IT", "BR02", passwordHash);
        ensureUser("IT003", "Rohan Kulkarni", "it3@bmb.bank", "IT", "BR03", passwordHash);
    }

    private void ensureHundredCustomers(String passwordHash) {
        for (int index = 1; index <= 100; index++) {
            String customerId = String.format("CUS%03d", index);
            String accountId = String.format("ACC%04d", 1000 + index);
            String branchId = String.format("BR%02d", ((index - 1) / 20) + 1);
            String email = index == 1 ? "customer@bmb.bank" : String.format("customer%03d@bmb.bank", index);
            String name = index == 1
                    ? "Amit Sharma"
                    : FIRST_NAMES[(index - 1) % FIRST_NAMES.length] + " "
                    + LAST_NAMES[((index - 1) / FIRST_NAMES.length) % LAST_NAMES.length];
            BigDecimal initialBalance = index == 1
                    ? new BigDecimal("12919.00")
                    : BigDecimal.valueOf(10000L + ((index % 10L) * 500L)).setScale(2);

            ensureUser(customerId, name, email, "CUSTOMER", branchId, passwordHash);
            ensureAccount(accountId, customerId, branchId, initialBalance);
        }
    }

    private void ensureUser(
            String id, String name, String email, String role, String branchId, String passwordHash) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE user_id = ?", Integer.class, id);
        if (count == null || count == 0) {
            jdbc.update("""
                    INSERT INTO app_users (user_id, name, email, password_hash, role, branch_id, status)
                    VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE')
                    """, id, name, email, passwordHash, role, branchId);
        } else {
            jdbc.update("UPDATE app_users SET status = 'ACTIVE', branch_id = ?, role = ? WHERE user_id = ?",
                    branchId, role, id);
        }
    }

    private void ensureAccount(String accountId, String customerId, String branchId, BigDecimal initialBalance) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bank_accounts WHERE account_id = ?", Integer.class, accountId);
        if (count == null || count == 0) {
            jdbc.update("""
                    INSERT INTO bank_accounts (account_id, customer_id, branch_id, balance, status)
                    VALUES (?, ?, ?, ?, 'ACTIVE')
                    """, accountId, customerId, branchId, initialBalance);
        } else {
            jdbc.update("""
                    UPDATE bank_accounts
                    SET status = CASE
                          WHEN balance <= 5000.00 AND status = 'ACTIVE' THEN 'BLOCKED'
                          ELSE status
                        END,
                        branch_id = ?
                    WHERE account_id = ?
                    """, branchId, accountId);
        }
    }

    private void deactivateLegacySeededAccounts() {
        jdbc.update("""
                UPDATE app_users SET status = 'INACTIVE'
                WHERE user_id IN ('LDR001', 'LDR002', 'ADM001', 'ADM002', 'ADM003', 'ADM004', 'ADM005',
                                  'MGR002', 'MGR003')
                """);
    }

    private void activateExistingSimulationCustomers() {
        jdbc.update("""
                UPDATE app_users SET status = 'ACTIVE'
                WHERE user_id IN ('MGR001', 'IT001', 'IT002', 'IT003')
                   OR (role = 'CUSTOMER' AND user_id LIKE 'CUS%' AND LENGTH(user_id) = 6)
                """);
    }

    private void resetDemoPassword(String passwordHash) {
        jdbc.update("""
                UPDATE app_users SET password_hash = ?
                WHERE status = 'ACTIVE'
                  AND (user_id IN ('MGR001', 'IT001', 'IT002', 'IT003')
                       OR (role = 'CUSTOMER' AND user_id LIKE 'CUS%' AND LENGTH(user_id) = 6))
                """, passwordHash);
    }
}
