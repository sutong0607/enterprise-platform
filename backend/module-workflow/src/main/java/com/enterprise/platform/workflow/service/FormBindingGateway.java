package com.enterprise.platform.workflow.service;

import java.util.Map;

/**
 * Port between the workflow engine and the form module.
 *
 * <p>Defined here (the workflow module owns the dependency direction) and implemented by the form
 * module, so workflow never queries form tables directly. When no implementation is present (for
 * example a deployment without the form module) starts without {@code formKey} keep working.
 */
public interface FormBindingGateway {

  /**
   * Resolve the ACTIVE form version (or the explicitly requested version, which must be ACTIVE),
   * validate/normalize the submitted data against that immutable schema and persist a form
   * instance. Called inside the workflow start transaction so a start failure rolls everything
   * back.
   */
  FormBinding createForStart(
      String formKey, Integer formVersion, String businessKey, Map<String, Object> formData);

  /** Link the workflow instance id after the wf_instance row has been inserted. */
  void linkInstance(long formInstanceId, long workflowInstanceId);

  /** Snapshot of the schema recorded by an instance (any status, including ARCHIVED). */
  FormSnapshot snapshot(String formKey, Integer formVersion);

  /**
   * Validate + persist form data edited from a pending approval task. The recorded version's schema
   * {@code settings.taskEditable} must be true.
   */
  Map<String, Object> updateDataForTask(long formInstanceId, Map<String, Object> formData);

  record FormBinding(
      Long formInstanceId,
      String formKey,
      Integer formVersion,
      String formName,
      Map<String, Object> data) {}

  record FormSnapshot(
      String formKey, Integer formVersion, String formName, Object schema, Object layout) {}
}
