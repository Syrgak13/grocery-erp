package kg.groceryerp.reporting.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import kg.groceryerp.reporting.application.DashboardService;
import kg.groceryerp.reporting.web.ReportViews.OwnerDashboardView;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Панель владельца (API.md §5.12, FR-171). */
@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Отчёты")
class DashboardController {

    private final DashboardService dashboard;

    DashboardController(DashboardService dashboard) {
        this.dashboard = dashboard;
    }

    @GetMapping("/owner")
    @RequiresRole(Role.OWNER)
    @Operation(summary = "Продажи сегодня, в тот же день прошлой недели и с начала месяца (FR-171)")
    OwnerDashboardView owner(CurrentUser user) {
        return OwnerDashboardView.of(dashboard.owner(user));
    }
}
