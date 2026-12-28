package com.thiago.servicedesk;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Angular owns these paths; reloading one must return the application. */
@Controller
class SpaController {
    @GetMapping({"/login", "/tickets", "/tickets/new", "/tickets/{id:\\d+}"})
    String index() {
        return "forward:/index.html";
    }
}
