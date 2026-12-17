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

package infra.app.logging.log4j2;

import org.apache.logging.log4j.message.MapMessage;
import org.apache.logging.log4j.message.SimpleMessage;
import org.junit.jupiter.api.Test;

import java.io.StringWriter;
import java.util.Map;

import infra.app.json.WritableJson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class StructuredMessageTests {

  @Test
  void usesPlainFormattingWhenJsonIsNotSupported() {
    var message = mock(MapMessage.class);
    given(message.getFormats()).willReturn(new String[] { "XML" });
    given(message.getFormattedMessage()).willReturn("fallback");

    assertThat(StructuredMessage.get(new SimpleMessage("plain"))).isEqualTo("plain");
    assertThat(StructuredMessage.get(message)).isEqualTo("fallback");
  }

  @Test
  void writesJsonToBothStringBuildersAndOtherAppendables() throws Exception {
    var message = new MapMessage<>(Map.of("status", "ready"));
    Object structured = StructuredMessage.get(message);
    assertThat(structured).isInstanceOf(WritableJson.class);
    var json = (WritableJson) structured;
    var writer = new StringWriter();
    json.to(writer);
    assertThat(json.toJsonString()).isEqualTo("{\"status\":\"ready\"}");
    assertThat(writer.toString()).isEqualTo(json.toJsonString());
  }

}
