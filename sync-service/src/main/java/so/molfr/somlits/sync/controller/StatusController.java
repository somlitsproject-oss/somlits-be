package so.molfr.somlits.sync.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import so.molfr.somlits.sync.model.StatusPage;
import so.molfr.somlits.sync.service.StatusService;

@RestController
public class StatusController {
    private final StatusService status;

    public StatusController(StatusService status) {
        this.status = status;
    }

    @GetMapping("/v1/sync/status")
    public StatusPage status(@RequestParam(required = false) String district,
                             @RequestParam(required = false) String after) {
        return status.status(district, after);
    }
}
