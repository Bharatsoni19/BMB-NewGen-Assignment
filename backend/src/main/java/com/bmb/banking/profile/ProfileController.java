package com.bmb.banking.profile;

import com.bmb.banking.auth.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/profiles")
public class ProfileController {
    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @PostMapping
    @org.springframework.web.bind.annotation.ResponseStatus(HttpStatus.CREATED)
    public ProfileDtos.ProfileResponse submit(@Valid @RequestBody ProfileDtos.Request request) {
        return profileService.submit(request);
    }

    @GetMapping
    public List<ProfileDtos.ProfileResponse> list(
            HttpServletRequest request,
            @RequestParam(defaultValue = "PENDING") String status) {
        return profileService.list(status, (SessionUser) request.getAttribute("actor"));
    }

    @PostMapping("/{requestId}/decision")
    public ProfileDtos.DecisionResponse decide(
            @PathVariable String requestId,
            @Valid @RequestBody ProfileDtos.Decision decision,
            HttpServletRequest request) {
        return profileService.decide(requestId, decision, (SessionUser) request.getAttribute("actor"));
    }
}
