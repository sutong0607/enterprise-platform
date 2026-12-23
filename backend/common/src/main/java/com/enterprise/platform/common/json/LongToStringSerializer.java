package com.enterprise.platform.common.json;

import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;

/** Serializes wrapper Long values as JSON strings to avoid JavaScript precision loss. */
public final class LongToStringSerializer extends ValueSerializer<Long> {

  public static final LongToStringSerializer INSTANCE = new LongToStringSerializer();

  private LongToStringSerializer() {}

  @Override
  public void serialize(Long value, JsonGenerator generator, SerializationContext context) {
    generator.writeString(Long.toString(value));
  }
}
