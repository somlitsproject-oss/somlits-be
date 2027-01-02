package so.molfr.somlits.approval.controller;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.approval.model.Coverage;
import so.molfr.somlits.approval.model.Holiday;
import so.molfr.somlits.approval.model.HolidayYear;
import so.molfr.somlits.approval.model.Reassignment;
import so.molfr.somlits.approval.model.Route;
import so.molfr.somlits.approval.model.SummaryPage;
import so.molfr.somlits.approval.service.AdminService;

/** What administrators and auditors call. */
@RestController
public class AdminController {
    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/v1/approvals")
    public SummaryPage list(@RequestParam String status, @RequestParam(required = false) String cursor,
                            @RequestParam(defaultValue = "50") int limit) {
        return adminService.list(status, cursor, limit);
    }

    @PostMapping("/v1/approvals/{id}/reassign")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reassign(@PathVariable UUID id, @RequestBody Reassignment request) {
        adminService.reassign(id, request);
    }

    @GetMapping("/v1/approvals/coverage")
    public List<Coverage> coverage(@RequestParam(required = false) String district) {
        return adminService.coverage(district);
    }

    @GetMapping("/v1/approval-routes")
    public List<Route> routes() {
        return adminService.routes();
    }

    @PutMapping("/v1/approval-routes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveRoute(@RequestBody Route route) {
        adminService.saveRoute(route);
    }

    @GetMapping("/v1/holidays")
    public List<Holiday> holidays(@RequestParam int year) {
        return adminService.holidays(year);
    }

    @PutMapping("/v1/holidays")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void saveHolidays(@RequestBody HolidayYear request) {
        adminService.saveHolidays(request);
    }
}
