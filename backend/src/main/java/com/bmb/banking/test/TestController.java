package com.bmb.banking.test;

import com.bmb.banking.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tests")
public class TestController {
    private final TestService testService;

    public TestController(TestService testService) {
        this.testService = testService;
    }

    @PostMapping("/{testId}")
    public TestDtos.Result run(@PathVariable String testId, HttpServletRequest request) {
        return testService.run(testId, (SessionUser) request.getAttribute("actor"));
    }

    @PostMapping("/run-all")
    public TestDtos.BatchResult runAll(HttpServletRequest request) {
        return testService.runAll((SessionUser) request.getAttribute("actor"));
    }

    @GetMapping("/runs")
    public java.util.List<TestDtos.Result> runs(
            HttpServletRequest request,
            @RequestParam(defaultValue = "50") int limit) {
        return testService.runs(limit, (SessionUser) request.getAttribute("actor"));
    }
}
