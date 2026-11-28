package com.splitledger.activity;

import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.splitledger.activity.dto.ActivityPage;
import com.splitledger.security.AuthenticatedUser;

@RestController
public class ActivityController {

    private final ActivityService activityService;

    public ActivityController(ActivityService activityService) {
        this.activityService = activityService;
    }

    /**
     * Newest first. {@code limit} 1–100 (default 30); pass the previous page's
     * {@code nextBefore} as {@code before} for older events.
     */
    @GetMapping("/api/groups/{groupId}/activity")
    public ActivityPage getActivity(@AuthenticationPrincipal AuthenticatedUser caller,
                                    @PathVariable UUID groupId,
                                    @RequestParam(required = false) Integer limit,
                                    @RequestParam(required = false) UUID before) {
        return activityService.getActivity(caller.id(), groupId, limit, before);
    }
}
