package com.cryoscientific.hrm.common;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Forwards React Router browser paths (like /login, /admin/employees, /employee/leaves)
 * to index.html so direct page refreshes work seamlessly when bundled inside Spring Boot.
 * API routes (/api/**) and ADMS device routes (/iclock/**) are never forwarded.
 */
@Controller
public class SpaForwardController {

    @GetMapping({
            "/",
            "/login",
            "/admin",
            "/admin/{path:[^\\.]*}",
            "/employee",
            "/employee/{path:[^\\.]*}"
    })
    public String forward() {
        return "forward:/index.html";
    }
}
