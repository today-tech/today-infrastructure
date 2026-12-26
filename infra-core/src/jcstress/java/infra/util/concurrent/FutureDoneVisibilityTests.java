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

package infra.util.concurrent;

import org.openjdk.jcstress.annotations.Actor;
import org.openjdk.jcstress.annotations.Expect;
import org.openjdk.jcstress.annotations.JCStressTest;
import org.openjdk.jcstress.annotations.Outcome;
import org.openjdk.jcstress.annotations.State;
import org.openjdk.jcstress.infra.results.I_Result;

import java.util.concurrent.CancellationException;

/**
 * A reader observing {@link Future#isDone()} must see the cancellation cause.
 */
@JCStressTest
@Outcome(id = "0", expect = Expect.ACCEPTABLE, desc = "尚未观察到完成")
@Outcome(id = "1", expect = Expect.ACCEPTABLE, desc = "已完成且取消原因可见")
@Outcome(id = "2", expect = Expect.FORBIDDEN, desc = "已完成但取消原因不可见")
@State
public class FutureDoneVisibilityTests {

  final Promise<Object> future = Future.forPromise();

  @Actor
  public void cancel() {
    future.cancel();
  }

  @Actor
  public void read(I_Result result) {
    if (future.isDone()) {
      result.r1 = future.getCause() instanceof CancellationException ? 1 : 2;
    }
  }

}
