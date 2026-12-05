package kg.groceryerp.reporting.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import kg.groceryerp.reporting.application.DashboardService;
import kg.groceryerp.reporting.web.ReportViews.OwnerDashboardView;
import kg.groceryerp.reporting.web.ReportViews.StaffDashboardView;
import kg.groceryerp.shared.security.Authenticated;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.RequiresRole;
import kg.groceryerp.shared.security.Role;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Панели OWNER и STAFF (API.md §5.12, FR-171, FR-173). */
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

    @GetMapping("/staff")
    @Authenticated
    @Operation(summary = "Сроки, малый остаток и свои продажи за сегодня — без денег магазина (FR-173)")
    StaffDashboardView staff(CurrentUser user) {
        return StaffDashboardView.of(dashboard.staff(user));
    }
}
