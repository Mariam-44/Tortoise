package com.tortoise.user;

/**
 * <ul>
 *   <li>FAN: registers for draws and confirms seats. Every new account starts here.</li>
 *   <li>ORGANIZER: creates events and manages only their own events.</li>
 *   <li>ADMIN: manages any event and changes user roles.</li>
 * </ul>
 */
public enum Role {
    ADMIN,
    ORGANIZER,
    FAN
}
