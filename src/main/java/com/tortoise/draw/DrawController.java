package com.tortoise.draw;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tortoise.draw.dto.DrawResponse;
import com.tortoise.security.Actor;

@RestController
@RequestMapping("/events/{eventId}/draw")
public class DrawController {

    private final DrawService service;

    public DrawController(DrawService service) {
        this.service = service;
    }

    /** The event's organizer or an ADMIN. */
    @PostMapping
    public DrawResponse draw(@PathVariable Long eventId, @AuthenticationPrincipal Jwt jwt) {
        return service.draw(eventId, Actor.from(jwt));
    }

    /** Public: the commitment before the draw; the seed and the results after it. */
    @GetMapping
    public DrawResponse summary(@PathVariable Long eventId) {
        return service.summary(eventId);
    }
}
