package com.lalo.shared;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** Writes a refusal outside MVC, even when the caller must not propagate transport errors. */
public interface ProblemResponses {
    void refuse(HttpServletRequest request, HttpServletResponse response, ApiException failure);
}
