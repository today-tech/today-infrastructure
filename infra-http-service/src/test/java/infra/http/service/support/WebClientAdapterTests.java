/*
 * Copyright 2002-present the original author or authors.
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

// Modifications Copyright 2017 - 2027 the TODAY authors.

package infra.http.service.support;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import infra.core.io.Resource;
import infra.http.MediaType;
import infra.http.ResponseEntity;
import infra.http.client.version.ApiVersionInserter;
import infra.http.service.annotation.GetExchange;
import infra.http.service.annotation.PostExchange;
import infra.http.service.invoker.HttpServiceProxyFactory;
import infra.http.uri.DefaultUriBuilderFactory;
import infra.http.uri.UriBuilderFactory;
import infra.util.LinkedMultiValueMap;
import infra.util.MultiValueMap;
import infra.web.annotation.PathVariable;
import infra.web.annotation.RequestAttribute;
import infra.web.annotation.RequestBody;
import infra.web.annotation.RequestParam;
import infra.web.annotation.RequestPart;
import infra.web.multipart.Part;
import infra.web.testfixture.MockMultipartFile;
import infra.webclient.WebClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @author <a href="https://github.com/TAKETODAY">Harry Yang</a>
 * @since 1.0
 */
class WebClientAdapterTests {

  private static final String ANOTHER_SERVER_RESPONSE_BODY = "Hello Infra 2!";

  private MockWebServer server;

  private MockWebServer anotherServer;

  @BeforeEach
  void setUp() {
    this.server = new MockWebServer();
    this.anotherServer = anotherServer();
  }

  @SuppressWarnings("ConstantConditions")
  @AfterEach
  void shutdown() throws IOException {
    if (this.server != null) {
      this.server.shutdown();
    }

    if (this.anotherServer != null) {
      this.anotherServer.shutdown();
    }
  }

  @Test
  void greeting() {
    prepareResponse(response ->
            response.setHeader("Content-Type", "text/plain").setBody("Hello Infra!"));

    StepVerifier.create(initService().getGreeting())
            .expectNext("Hello Infra!")
            .expectComplete()
            .verify(Duration.ofSeconds(5));
  }

  @Test
  void greetingWithRequestAttribute() {
    Map<String, Object> attributes = new HashMap<>();

    WebClient webClient = WebClient.builder()
            .baseURI(this.server.url("/").toString())
            .filter((request, next) -> {
              attributes.putAll(request.attributes());
              return next.exchange(request);
            })
            .build();

    prepareResponse(response ->
            response.setHeader("Content-Type", "text/plain").setBody("Hello Infra!"));

    StepVerifier.create(initService(webClient, Service.class).getGreetingWithAttribute("myAttributeValue"))
            .expectNext("Hello Infra!")
            .expectComplete()
            .verify(Duration.ofSeconds(5));

    assertThat(attributes).containsEntry("myAttribute", "myAttributeValue");
  }

  @Test
  void uri() throws Exception {
    String expectedBody = "hello";
    prepareResponse(response -> response.setResponseCode(200).setBody(expectedBody));

    URI dynamicUri = this.server.url("/greeting/123").uri();
    String actualBody = initService().getGreetingById(dynamicUri, "456");

    assertThat(actualBody).isEqualTo(expectedBody);
    assertThat(this.server.takeRequest().getRequestUrl().uri()).isEqualTo(dynamicUri);
  }

  @Test
  void formDataWithCharset() throws Exception {
    prepareResponse(response -> response.setResponseCode(201));

    initService().postFormWithCharset("valu\u00e9 1");

    RecordedRequest request = this.server.takeRequest();
    assertThat(request.getHeaders().get("Content-Type")).isEqualTo("application/x-www-form-urlencoded;charset=UTF-8");
    assertThat(request.getPath()).isEqualTo("/form");
    assertThat(request.getBody().readUtf8()).isEqualTo("param1=valu%C3%A9+1");
  }

  @Test
  void formData() throws Exception {
    prepareResponse(response -> response.setResponseCode(201));

    MultiValueMap<String, String> map = new LinkedMultiValueMap<>();
    map.add("param1", "value 1");
    map.add("param2", "value 2");

    initService().postForm(map);

    RecordedRequest request = this.server.takeRequest();
    assertThat(request.getHeaders().get("Content-Type")).isEqualTo("application/x-www-form-urlencoded");
    assertThat(request.getBody().readUtf8()).isEqualTo("param1=value+1&param2=value+2");
  }

  @Test
  void multipart() throws InterruptedException {
    prepareResponse(response -> response.setResponseCode(201));
    String fileName = "testFileName";
    String originalFileName = "originalTestFileName.json";
    Part file = new MockMultipartFile(fileName, originalFileName,
            MediaType.APPLICATION_JSON_VALUE, "test".getBytes());

    initService().postMultipart(file.getResource(), "test2");

    RecordedRequest request = this.server.takeRequest();
    assertThat(request.getHeaders().get("Content-Type")).startsWith("multipart/form-data;boundary=");
    assertThat(request.getBody().readUtf8())
            .containsSubsequence("Content-Disposition: form-data; name=\"file\"; filename=\"originalTestFileName.json\"",
                    "Content-Type: application/json", "Content-Length: 4", "test",
                    "Content-Disposition: form-data; name=\"anotherPart\"",
                    "Content-Type: text/plain;charset=UTF-8", "Content-Length: 5", "test2");
  }

  @Test
  void uriBuilderFactory() throws Exception {
    String ignoredResponseBody = "hello";
    prepareResponse(response -> response.setResponseCode(200).setBody(ignoredResponseBody));
    UriBuilderFactory factory = new DefaultUriBuilderFactory(this.anotherServer.url("/").toString());

    String actualBody = initService().getWithUriBuilderFactory(factory);

    assertThat(actualBody).isEqualTo(ANOTHER_SERVER_RESPONSE_BODY);
    assertThat(this.anotherServer.takeRequest().getPath()).isEqualTo("/greeting");
    assertThat(this.server.getRequestCount()).isEqualTo(0);
  }

  @Test
  void uriBuilderFactoryWithPathVariableAndRequestParam() throws Exception {
    String ignoredResponseBody = "hello";
    prepareResponse(response -> response.setResponseCode(200).setBody(ignoredResponseBody));
    UriBuilderFactory factory = new DefaultUriBuilderFactory(this.anotherServer.url("/").toString());

    String actualBody = initService().getWithUriBuilderFactory(factory, "123", "test");

    assertThat(actualBody).isEqualTo(ANOTHER_SERVER_RESPONSE_BODY);
    assertThat(this.anotherServer.takeRequest().getPath()).isEqualTo("/greeting/123?param=test");
    assertThat(this.server.getRequestCount()).isEqualTo(0);
  }

  @Test
  void ignoredUriBuilderFactory() throws Exception {
    String expectedResponseBody = "hello";
    prepareResponse(response -> response.setResponseCode(200).setBody(expectedResponseBody));
    URI dynamicUri = this.server.url("/greeting/123").uri();
    UriBuilderFactory factory = new DefaultUriBuilderFactory(this.anotherServer.url("/").toString());

    String actualBody = initService().getWithIgnoredUriBuilderFactory(dynamicUri, factory);

    assertThat(actualBody).isEqualTo(expectedResponseBody);
    assertThat(this.server.takeRequest().getRequestUrl().uri()).isEqualTo(dynamicUri);
    assertThat(this.anotherServer.getRequestCount()).isEqualTo(0);
  }

  @Test
  void postSet() throws InterruptedException {
    prepareResponse(response -> response.setResponseCode(201));

    Set<Person> persons = new LinkedHashSet<>();
    persons.add(new Person("John"));
    persons.add(new Person("Richard"));

    initService().postPersonSet(persons);

    RecordedRequest request = server.takeRequest();
    assertThat(request.getMethod()).isEqualTo("POST");
    assertThat(request.getPath()).isEqualTo("/persons");
    assertThat(request.getBody().readUtf8()).isEqualTo("[{\"name\":\"John\"},{\"name\":\"Richard\"}]");
  }

  @Test
  void getBodyWithGenericReturnType() {
    prepareResponse(r -> r.setHeader("Content-Type", "application/json").setBody("{\"name\":\"Karl\"}"));
    Person person = initService(PersonClient.class).getBody();

    assertThat(person.getName()).isEqualTo("Karl");
  }

  @Test
  void getEntityWithGenericReturnType() {
    prepareResponse(r -> r.setHeader("Content-Type", "application/json").setBody("{\"name\":\"Karl\"}"));
    ResponseEntity<Person> entity = initService(PersonClient.class).getEntity();

    assertThat(entity.getBody().getName()).isEqualTo("Karl");
  }

  @Test
  void greetingWithDefaultApiVersion() throws InterruptedException {
    prepareResponse(builder -> builder.setHeader("Content-Type", "text/plain").setBody("Hello Infra 2!"));

    WebClient webClient = WebClient.builder()
            .baseURI(this.server.url("/").toString())
            .defaultApiVersion("1.0")
            .apiVersionInserter(ApiVersionInserter.forHeader("X-Version"))
            .build();

    StepVerifier.create(initService(webClient, Service.class).getGreeting())
            .expectNext("Hello Infra 2!")
            .expectComplete()
            .verify(Duration.ofSeconds(5));

    RecordedRequest request = this.server.takeRequest();
    assertThat(request.getHeaders().get("X-Version")).isEqualTo("1.0");
  }

  private static MockWebServer anotherServer() {
    MockWebServer anotherServer = new MockWebServer();
    MockResponse response = new MockResponse();
    response.setHeader("Content-Type", "text/plain").setBody(ANOTHER_SERVER_RESPONSE_BODY);
    anotherServer.enqueue(response);
    return anotherServer;
  }

  @Test
  void postPublisherBodyWithGenericType() throws Exception {
    prepareResponse(r -> r.setResponseCode(200));
    initService(AnimalClient.class).postPublisherBody(Mono.just(List.of(new Cat("Tom")))).block(Duration.ofSeconds(5));
    assertThat(this.server.takeRequest().getBody().readUtf8()).isEqualTo("[{\"@type\":\"cat\",\"name\":\"Tom\"}]");
  }

  @Test
  void postPublisherPartWithGenericType() throws Exception {
    prepareResponse(r -> r.setResponseCode(200));
    initService(AnimalClient.class).postPublisherPart(Mono.just(List.of(new Cat("Tom")))).block(Duration.ofSeconds(5));
    assertThat(this.server.takeRequest().getBody().readUtf8()).contains("[{\"@type\":\"cat\",\"name\":\"Tom\"}]");
  }

  private Service initService() {
    WebClient webClient = WebClient.create(this.server.url("/").toString());
    return initService(webClient, Service.class);
  }

  private <S> S initService(Class<S> serviceType) {
    WebClient webClient = WebClient.builder().baseURI(this.server.url("/").toString()).build();
    return initService(webClient, serviceType);
  }

  private <S> S initService(WebClient webClient, Class<S> serviceType) {
    WebClientAdapter adapter = WebClientAdapter.forClient(webClient);
    return HttpServiceProxyFactory.forAdapter(adapter).createClient(serviceType);
  }

  private void prepareResponse(Consumer<MockResponse> consumer) {
    MockResponse response = new MockResponse();
    consumer.accept(response);
    this.server.enqueue(response);
  }

  private interface Service {

    @GetExchange("/greeting")
    Mono<String> getGreeting();

    @GetExchange("/greeting")
    Mono<String> getGreetingWithAttribute(@RequestAttribute String myAttribute);

    @GetExchange("/greetings/{id}")
    String getGreetingById(@Nullable URI uri, @PathVariable String id);

    @PostExchange(url = "/form", contentType = "application/x-www-form-urlencoded;charset=UTF-8")
    void postFormWithCharset(@RequestParam String param1);

    @PostExchange(contentType = "application/x-www-form-urlencoded")
    void postForm(@RequestParam MultiValueMap<String, String> params);

    @PostExchange
    void postMultipart(Resource file, @RequestPart String anotherPart);

    @GetExchange("/greeting")
    String getWithUriBuilderFactory(UriBuilderFactory uriBuilderFactory);

    @GetExchange("/greeting/{id}")
    String getWithUriBuilderFactory(UriBuilderFactory uriBuilderFactory,
            @PathVariable String id, @RequestParam String param);

    @GetExchange("/greeting")
    String getWithIgnoredUriBuilderFactory(URI uri, UriBuilderFactory uriBuilderFactory);

    @PostExchange("/persons")
    void postPersonSet(@RequestBody Set<Person> set);
  }

  static final class Person {

    private final String name;

    Person(String name) {
      this.name = name;
    }

    public String getName() {
      return this.name;
    }

  }

  private interface BaseClient<T> {

    @GetExchange
    T getBody();

    @GetExchange
    ResponseEntity<T> getEntity();
  }

  private interface PersonClient extends BaseClient<Person> {
  }

  @JsonTypeInfo(use = JsonTypeInfo.Id.NAME)
  @JsonSubTypes(@JsonSubTypes.Type(value = Cat.class, name = "cat"))
  interface Animal {
  }

  record Cat(String name) implements Animal {
  }

  private interface GenericClient<T> {

    @PostExchange("/animals")
    Mono<Void> postPublisherBody(@RequestBody Mono<List<T>> body);

    @PostExchange("/animals")
    Mono<Void> postPublisherPart(@RequestPart("animals") Mono<List<T>> animals);
  }

  private interface AnimalClient extends GenericClient<Animal> {
  }

}
