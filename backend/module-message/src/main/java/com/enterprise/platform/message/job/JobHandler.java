package com.enterprise.platform.message.job;

/** A named unit of scheduled work. invoke_target in sys_job must match {@link #name()}. */
public interface JobHandler {

  String name();

  void execute(JobContext context) throws Exception;

  record JobContext(long tenantId, long jobId, String jobName, int attempt) {}
}
