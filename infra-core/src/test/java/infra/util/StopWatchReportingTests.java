/*
 * Copyright 2017 - 2026 the TODAY authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package infra.util;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StopWatchReportingTests {

  @Test
  void reportsCompletedTasksInBothUnitsWithoutDependingOnElapsedTime() {
    var watch = new StopWatch("report");
    assertThat(watch.isRunning()).isFalse();
    assertThatIllegalStateException().isThrownBy(watch::lastTaskInfo);
    assertThatIllegalStateException().isThrownBy(watch::stop);
    assertThat(watch.prettyPrint()).contains("No task info kept");

    watch.start("scan");
    assertThat(watch.isRunning()).isTrue();
    assertThat(watch.currentTaskName()).isEqualTo("scan");
    assertThatIllegalStateException().isThrownBy(watch::start);
    watch.stop();

    assertThat(watch.currentTaskName()).isNull();
    assertThat(watch.getTaskCount()).isEqualTo(1);
    assertThat(watch.getTaskInfo()).containsExactly(watch.lastTaskInfo());
    assertThat(watch.getLastTaskName()).isEqualTo("scan");
    assertThat(watch.getLastTaskTimeNanos()).isEqualTo(watch.getTotalTimeNanos());
    assertThat(watch.getLastTaskTimeMillis()).isEqualTo(watch.getTotalTimeMillis());
    assertThat(watch.prettyPrint(TimeUnit.NANOSECONDS)).contains("Nanoseconds", "scan");
    assertThat(watch.prettyPrint(TimeUnit.SECONDS)).contains("Seconds", "scan");
    assertThat(watch.toString()).contains("[scan] took");
  }

  @Test
  void disablingHistoryKeepsTheLatestTaskAndTotals() {
    var watch = new StopWatch();
    watch.setKeepTaskList(false);
    watch.start();
    watch.stop();

    assertThat(watch.getTaskCount()).isEqualTo(1);
    assertThat(watch.getLastTaskName()).isEmpty();
    assertThat(watch.getLastTaskTimeNanos()).isEqualTo(watch.getTotalTimeNanos());
    assertThatThrownBy(watch::getTaskInfo).isInstanceOf(UnsupportedOperationException.class);
    assertThat(watch.toString()).endsWith("; no task info kept");

    watch.setKeepTaskList(true);
    watch.start("second");
    watch.stop();
    assertThat(watch.getTaskCount()).isEqualTo(2);
    assertThat(watch.getTaskInfo()).extracting(StopWatch.TaskInfo::getTaskName).containsExactly("second");
  }

}
