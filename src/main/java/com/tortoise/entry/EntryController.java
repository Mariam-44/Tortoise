package com.tortoise.entry;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.tortoise.entry.dto.EntryResponse;
import com.tortoise.security.Actor;

/**
 * Fan-facing endpoints (FAN role, see SecurityConfig). The fan id always comes from the validated
 * token, never from the request, so nobody can register, read or confirm someone else's entry.
 */
@RestController
@RequestMapping("/events/{eventId}/entries")
public class EntryController {

    private final EntryService service;

    public EntryController(EntryService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EntryResponse register(@PathVariable Long eventId, @AuthenticationPrincipal Jwt jwt) {
        return service.register(eventId, Actor.from(jwt).fanId());
    }

    @GetMapping("/me")
    public EntryResponse myEntry(@PathVariable Long eventId, @AuthenticationPrincipal Jwt jwt) {
        return service.myEntry(eventId, Actor.from(jwt).fanId());
    }

    @PostMapping("/me/confirm")
    public EntryResponse confirm(@PathVariable Long eventId, @AuthenticationPrincipal Jwt jwt) {
        return service.confirm(eventId, Actor.from(jwt).fanId());
    }
}
