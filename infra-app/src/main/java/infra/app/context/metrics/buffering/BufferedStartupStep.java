/*
 * Copyright 2012-present the original author or authors.
 */

// Modifications Copyright 2017 - 2026 the TODAY authors.

package infra.app.context.metrics.buffering;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import infra.core.metrics.StartupStep;
import infra.util.Assert;

final class BufferedStartupStep implements StartupStep {

  private final @Nullable BufferedStartupStep parent;

  private final String name;

  private final long id;

  private final Instant startTime;

  private final Consumer<BufferedStartupStep> recorder;

  private final List<Tag> tags = new ArrayList<>();

  private volatile boolean ended;

  BufferedStartupStep(@Nullable BufferedStartupStep parent, String name, long id, Instant startTime,
          Consumer<BufferedStartupStep> recorder) {
    this.parent = parent;
    this.name = name;
    this.id = id;
    this.startTime = startTime;
    this.recorder = recorder;
  }

  @Nullable BufferedStartupStep getParent() {
    return this.parent;
  }

  @Override
  public String getName() {
    return this.name;
  }

  @Override
  public long getId() {
    return this.id;
  }

  @Override
  public @Nullable Long getParentId() {
    return this.parent == null ? null : this.parent.getId();
  }

  Instant getStartTime() {
    return this.startTime;
  }

  @Override
  public synchronized Tags getTags() {
    return List.copyOf(this.tags)::iterator;
  }

  @Override
  public StartupStep tag(String key, Supplier<String> value) {
    return tag(key, value.get());
  }

  @Override
  public synchronized StartupStep tag(String key, String value) {
    Assert.state(!this.ended, "StartupStep has already ended.");
    this.tags.add(new DefaultTag(key, value));
    return this;
  }

  @Override
  public void end() {
    synchronized(this) {
      if (this.ended) {
        return;
      }
      this.ended = true;
    }
    this.recorder.accept(this);
  }

  boolean isEnded() {
    return this.ended;
  }

  private record DefaultTag(String key, String value) implements Tag {

    @Override
    public String getKey() {
      return this.key;
    }

    @Override
    public String getValue() {
      return this.value;
    }
  }
}
