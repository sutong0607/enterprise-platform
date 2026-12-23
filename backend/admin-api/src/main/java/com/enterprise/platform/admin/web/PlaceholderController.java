package com.enterprise.platform.admin.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Stage 0 placeholder endpoint used only to prove that the MVC stack serves requests. */
@RestController
@RequestMapping("/placeholder")
@Tag(name = "Placeholder", description = "Stage 0 skeleton endpoint; not a business API")
public class PlaceholderController {

  @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
  @Operation(
      summary = "Placeholder ping",
      description = "Returns 200 and a fixed payload to verify the backend skeleton.")
  public Map<String, String> ping() {
    return Map.of("status", "ok", "message", "Stage 0 skeleton is alive");
  }
}
