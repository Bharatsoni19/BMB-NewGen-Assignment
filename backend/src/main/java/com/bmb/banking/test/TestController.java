package com.bmb.banking.test;

import com.bmb.banking.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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
}
