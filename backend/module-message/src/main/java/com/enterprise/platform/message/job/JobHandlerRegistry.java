package com.enterprise.platform.message.job;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/** Resolves invoke_target values against the registered handlers (no arbitrary bean invocation). */
@Component
public class JobHandlerRegistry {

  private final Map<String, JobHandler> handlers = new TreeMap<>();

  public JobHandlerRegistry(List<JobHandler> handlerList) {
    for (JobHandler handler : handlerList) {
      handlers.put(handler.name(), handler);
    }
  }

  public JobHandler find(String name) {
    return name == null ? null : handlers.get(name.trim());
  }

  public Set<String> names() {
    return handlers.keySet();
  }
}
