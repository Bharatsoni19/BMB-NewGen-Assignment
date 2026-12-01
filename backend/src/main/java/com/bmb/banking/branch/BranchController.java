package com.bmb.banking.branch;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/branches")
public class BranchController {
    private final JdbcTemplate jdbc;

    public BranchController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public List<Branch> list() {
        return jdbc.query("""
                SELECT branch_id, name, city, code
                FROM branches
                WHERE branch_id IN ('BR01', 'BR02', 'BR03', 'BR04', 'BR05')
                ORDER BY branch_id
                """, (rs, rowNum) -> new Branch(
                rs.getString("branch_id"),
                rs.getString("name"),
                rs.getString("city"),
                rs.getString("code")));
    }

    public record Branch(String id, String name, String city, String code) {
    }
}
