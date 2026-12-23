package com.lalo.search.internal.web;

import com.lalo.identity.CurrentUser;
import com.lalo.identity.Permission;
import com.lalo.identity.RequiresPermission;
import com.lalo.search.internal.SearchErrorCode;
import com.lalo.search.internal.index.SearchUnavailableException;
import com.lalo.search.internal.query.MemberSearch;
import com.lalo.search.internal.query.MessageSearch;
import com.lalo.shared.ApiException;
import com.lalo.shared.CursorQuery;
import com.lalo.shared.OrgId;
import com.lalo.shared.RateLimited;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SearchController {
    private final MemberSearch members;

    private final MessageSearch messages;

    SearchController(MemberSearch members, MessageSearch messages) {
        this.members = members;
        this.messages = messages;
    }

    @Operation(operationId = "searchMembers", summary = "Find members of this organization", description = """
            Finds active members whose username, nickname or email address starts with the words in q (SRC-01). \
            Nicknames also match with small spelling errors (SRC-08). Only Owners and Admins get email addresses \
            and email highlights. Results never contain profile names (ORG-19).""")
    @ApiResponse(responseCode = "200", description = "Best match first.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED. Wait before trying again.",
            headers = @Header(name = "Retry-After", required = true, schema = @Schema(type = "integer", minimum = "1")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "503",
            description = "SEARCH_UNAVAILABLE. Try again after Retry-After seconds.",
            headers = @Header(name = "Retry-After", required = true, schema = @Schema(type = "integer", minimum = "1")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresPermission(Permission.SEARCH_USE)
    @RateLimited("search") // TRD 9.6: 30/min per user, member and message search together
    @GetMapping("/v1/orgs/{orgId}/search/members")
    MemberSearchResponse members(
            CurrentUser me,
            @PathVariable UUID orgId,
            @Parameter(
                            required = true,
                            description =
                                    "1 to 100 characters. Blank or missing gives NOT_BLANK. Longer text gives SIZE.",
                            schema = @Schema(minLength = 1, maxLength = 100))
                    @RequestParam(required = false)
                    @Nullable
                    String q,
            @ParameterObject @Valid CursorQuery page) {
        return available(() -> MemberSearchResponse.of(
                members.search(me.userId(), new OrgId(orgId), q, page.cursor(), page.limitOrDefault())));
    }

    @Operation(operationId = "searchMessages", summary = "Search messages", description = """
        Finds messages only in the DMs and groups that you are in now, in this organization (SRC-02, SRC-07). \
        Each hit has conversationId and seq. Open it with GET /v1/orgs/{orgId}/conversations/{conversationId}/messages \
        ?afterSeq={seq − 1}. A page can hold fewer items than limit; continue while nextCursor is not null.""")
    @ApiResponse(responseCode = "200", description = "Matching messages.", useReturnTypeSchema = true)
    @ApiResponse(
            responseCode = "429",
            description = "RATE_LIMITED. Wait before trying again.",
            headers = @Header(name = "Retry-After", required = true, schema = @Schema(type = "integer", minimum = "1")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @ApiResponse(
            responseCode = "503",
            description = "SEARCH_UNAVAILABLE. Try again after Retry-After seconds.",
            headers = @Header(name = "Retry-After", required = true, schema = @Schema(type = "integer", minimum = "1")),
            content =
                    @Content(
                            mediaType = "application/problem+json",
                            schema = @Schema(ref = "#/components/schemas/Problem")))
    @RequiresPermission(Permission.SEARCH_USE)
    @RateLimited("search")
    @GetMapping("/v1/orgs/{orgId}/search/messages")
    MessageSearchResponse messages(
            CurrentUser me,
            @PathVariable UUID orgId,
            @ParameterObject MessageSearchParams params,
            @ParameterObject @Valid CursorQuery page) {
        return available(() -> MessageSearchResponse.of(messages.search(
                me.userId(), new OrgId(orgId), params.criteria(), page.cursor(), page.limitOrDefault())));
    }

    private static <T> T available(Supplier<T> search) {
        try {
            return search.get();
        } catch (SearchUnavailableException unavailable) {
            throw ApiException.unavailable(SearchErrorCode.SEARCH_UNAVAILABLE, unavailable.retryAfter()); // Q11
        }
    }
}
