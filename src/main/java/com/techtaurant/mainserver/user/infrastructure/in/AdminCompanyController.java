package com.techtaurant.mainserver.user.infrastructure.in;

import com.techtaurant.mainserver.common.dto.ApiResponse;
import com.techtaurant.mainserver.common.swagger.ApiErrorResponses;
import com.techtaurant.mainserver.security.SecurityConstants;
import com.techtaurant.mainserver.user.application.CompanyAdminService;
import com.techtaurant.mainserver.user.dto.CompanyResponse;
import com.techtaurant.mainserver.user.dto.CreateCompanyRequest;
import com.techtaurant.mainserver.user.dto.CreateUserTokenRequest;
import com.techtaurant.mainserver.user.dto.UserTokenResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(SecurityConstants.ADMIN_API_PREFIX + "/companies")
@RequiredArgsConstructor
public class AdminCompanyController implements AdminCompanyControllerDocs {
    private final CompanyAdminService companyAdminService;

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Override
    public ApiResponse<CompanyResponse> createCompany(@Valid @RequestBody CreateCompanyRequest request) {
        return ApiResponse.created(companyAdminService.createCompany(request));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @GetMapping
    @Override
    public ApiResponse<List<CompanyResponse>> getCompanies() {
        return ApiResponse.ok(companyAdminService.getCompanies());
    }

    @ApiErrorResponses(includeAuthenticationErrors = true, includeValidationError = true)
    @PostMapping("/{companyUserId}/tokens")
    @ResponseStatus(HttpStatus.CREATED)
    @Override
    public ApiResponse<UserTokenResponse> createCompanyToken(
            @PathVariable UUID companyUserId, @Valid @RequestBody CreateUserTokenRequest request) {
        return ApiResponse.created(companyAdminService.createCompanyToken(companyUserId, request));
    }

    @ApiErrorResponses(includeAuthenticationErrors = true)
    @DeleteMapping("/{companyUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Override
    public void deleteCompany(@PathVariable UUID companyUserId) {
        companyAdminService.deleteCompany(companyUserId);
    }
}
