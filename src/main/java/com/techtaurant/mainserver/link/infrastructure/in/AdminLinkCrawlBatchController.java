package com.techtaurant.mainserver.link.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.link.application.LinkBatchRunService;
import com.techtaurant.mainserver.link.application.LinkCrawlBatchAdminService;
import com.techtaurant.mainserver.link.application.LinkCrawlFailedJobLinkRegistrationService;
import com.techtaurant.mainserver.link.dto.CreateLinkCrawlBatchRequest;
import com.techtaurant.mainserver.link.dto.LinkBatchRunResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlBatchListItemResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlBatchResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlFailedJobResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlFailedJobRetryResponse;
import com.techtaurant.mainserver.link.dto.LinkCrawlRunResponse;
import com.techtaurant.mainserver.link.dto.RegisterFailedJobLinkRequest;
import com.techtaurant.mainserver.security.SecurityConstants;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminLinkCrawlBatchController implements AdminLinkCrawlBatchControllerDocs {
    private final LinkCrawlBatchAdminService linkCrawlBatchAdminService;
    private final LinkBatchRunService linkBatchRunService;
    private final LinkCrawlFailedJobLinkRegistrationService linkCrawlFailedJobLinkRegistrationService;

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @PostMapping(SecurityConstants.ADMIN_API_PREFIX + "/companies/{companyUserId}/link-crawl-batches")
    @ResponseStatus(HttpStatus.CREATED)
    @Override
    public ApiResponse<LinkCrawlBatchResponse> createBatch(
            @PathVariable UUID companyUserId, @Valid @RequestBody CreateLinkCrawlBatchRequest request) {
        return ApiResponse.created(linkCrawlBatchAdminService.createBatch(companyUserId, request));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @GetMapping(SecurityConstants.ADMIN_API_PREFIX + "/companies/{companyUserId}/link-crawl-batches")
    @Override
    public ApiResponse<List<LinkCrawlBatchListItemResponse>> getBatches(@PathVariable UUID companyUserId) {
        return ApiResponse.ok(linkCrawlBatchAdminService.getBatches(companyUserId));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @PostMapping(SecurityConstants.ADMIN_API_PREFIX + "/link-crawl-batches/{batchId}/runs")
    @Override
    public ApiResponse<LinkBatchRunResponse> runBatch(@PathVariable UUID batchId) {
        return ApiResponse.ok(linkBatchRunService.run(batchId));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @GetMapping(SecurityConstants.ADMIN_API_PREFIX + "/link-crawl-batches/{batchId}/runs")
    @Override
    public ApiResponse<List<LinkCrawlRunResponse>> getRuns(@PathVariable UUID batchId) {
        return ApiResponse.ok(linkBatchRunService.getRuns(batchId));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @GetMapping(SecurityConstants.ADMIN_API_PREFIX + "/link-crawl-batches/{batchId}/failed-jobs")
    @Override
    public ApiResponse<List<LinkCrawlFailedJobResponse>> getBatchFailedJobs(
            @PathVariable UUID batchId, @RequestParam(required = false) Boolean resolved) {
        return ApiResponse.ok(linkBatchRunService.getBatchFailedJobs(batchId, resolved));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @PostMapping(SecurityConstants.ADMIN_API_PREFIX + "/link-crawl-failed-jobs/{failedJobId}/links")
    @ResponseStatus(HttpStatus.CREATED)
    @Override
    public ApiResponse<Unit> registerFailedJobLink(
            @PathVariable UUID failedJobId, @Valid @RequestBody RegisterFailedJobLinkRequest request) {
        linkCrawlFailedJobLinkRegistrationService.registerLink(failedJobId, request);
        return ApiResponse.created(Unit.INSTANCE);
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @GetMapping(SecurityConstants.ADMIN_API_PREFIX + "/link-crawl-runs/{runId}/failed-jobs")
    @Override
    public ApiResponse<List<LinkCrawlFailedJobResponse>> getRunFailedJobs(@PathVariable UUID runId) {
        return ApiResponse.ok(linkBatchRunService.getUnresolvedFailedJobs(runId));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @PostMapping(SecurityConstants.ADMIN_API_PREFIX + "/link-crawl-runs/{runId}/failed-job-retries")
    @Override
    public ApiResponse<LinkCrawlFailedJobRetryResponse> retryRunFailedJobs(@PathVariable UUID runId) {
        return ApiResponse.ok(linkBatchRunService.retryRunFailedJobs(runId));
    }
}
