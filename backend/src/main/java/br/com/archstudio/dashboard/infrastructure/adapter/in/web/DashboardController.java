package br.com.archstudio.dashboard.infrastructure.adapter.in.web;

import br.com.archstudio.dashboard.application.port.in.ViewDashboard;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Dashboard")
class DashboardController {

    private final ViewDashboard dashboard;

    DashboardController(ViewDashboard dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/api/v1/dashboard")
    ViewDashboard.Dashboard view() {
        return dashboard.view();
    }
}
