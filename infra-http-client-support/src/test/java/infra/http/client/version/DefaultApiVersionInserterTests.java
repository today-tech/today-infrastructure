package infra.http.client.version;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

/**
 * @author <a href="https://github.com/TAKETODAY">海子 Yang</a>
 * @since 1.0
 */
class DefaultApiVersionInserterTests {

  @Test
  void insertVersionViaPathPreservesExistingEncoding() {
    URI result = ApiVersionInserter.forPathSegment(0).insertVersion("1", URI.create("/path?q=%20"));
    assertThat(result.toString()).isEqualTo("/1/path?q=%20");
  }

  @ParameterizedTest
  @CsvSource({
          "/api/users, 0, /v2/api/users",
          "/api/users, 1, /api/v2/users",
          "/api/users, 2, /api/users/v2",
          "/api//users/, 1, /api/v2/users/",
          "/api/users//, 2, /api/users/v2/",
          "/api/users/, 2, /api/users/v2/",
          "https://example.com//api/users, 0, https://example.com/v2/api/users",
          "/api/a%2Fb, 1, /api/v2/a%2Fb",
          "/api/./users/../, 2, /api/./v2/users/../",
          "api/users/, 0, /v2/api/users/",
          "//example.com/api, 0, //example.com/v2/api",
          "//example.com, 0, //example.com/v2",
          "https://example.com, 0, https://example.com/v2",
          "https://example.com///, 0, https://example.com/v2",
          "?q=%20, 0, /v2?q=%20",
          "'', 0, /v2",
          "/, 0, /v2"
  })
  void insertVersionViaPath(String input, int index, String expected) {
    URI result = ApiVersionInserter.forPathSegment(index).insertVersion("v2", URI.create(input));
    assertThat(result.toString()).isEqualTo(expected);
  }

  @ParameterizedTest
  @CsvSource({
          "v%202",
          "%E4%B8%AD%E6%96%87",
          "a%2Fb",
          "a%25b"
  })
  void insertVersionViaPathPreservesEncodedVersion(String encodedVersion) {
    ApiVersionInserter inserter = ApiVersionInserter.builder()
            .usePathSegment(1).withVersionFormatter(version -> encodedVersion).build();

    URI result = inserter.insertVersion(2, URI.create("/api/users"));

    assertThat(result.getRawPath()).isEqualTo("/api/" + encodedVersion + "/users");
  }

  @ParameterizedTest
  @CsvSource({ "v 2", "中文", "a/b", "a%b" })
  void insertVersionViaPathRejectsUnencodedVersion(String version) {
    ApiVersionInserter inserter = ApiVersionInserter.forPathSegment(1);

    assertThatIllegalArgumentException().isThrownBy(() -> inserter.insertVersion(version, URI.create("/api/users")));
  }

  @Test
  void insertVersionViaPathPreservesOtherUriComponents() {
    URI uri = URI.create("HTTPS://u%3Aer@Example.com:443/api/users/?q=%20&x=%2f#de%74ail");

    URI result = ApiVersionInserter.forPathSegment(1).insertVersion("v2", uri);

    assertThat(result.getRawPath()).isEqualTo("/api/v2/users/");
    assertThat(result.getScheme()).isEqualTo(uri.getScheme());
    assertThat(result.getRawAuthority()).isEqualTo(uri.getRawAuthority());
    assertThat(result.getRawQuery()).isEqualTo(uri.getRawQuery());
    assertThat(result.getRawFragment()).isEqualTo(uri.getRawFragment());
  }

  @Test
  void insertEmptyVersionViaPathLeavesUriUnchanged() {
    URI uri = URI.create("/api/users/");

    assertThat(ApiVersionInserter.forPathSegment(1).insertVersion("", uri)).isEqualTo(uri);
  }

  @Test
  void negativePathSegmentIndexIsRejectedAtBuildTime() {
    assertThatIllegalArgumentException().isThrownBy(() -> ApiVersionInserter.forPathSegment(-1))
            .withMessage("Path segment index must be non-negative: -1");
    assertThatIllegalArgumentException().isThrownBy(() -> ApiVersionInserter.builder().usePathSegment(-1).build())
            .withMessage("Path segment index must be non-negative: -1");
  }

  @ParameterizedTest
  @CsvSource({ "/api//users/, 3", "https://example.com///, 1" })
  void pathSegmentIndexAboveSegmentCountIsRejected(String input, int index) {
    ApiVersionInserter inserter = ApiVersionInserter.forPathSegment(index);
    URI uri = URI.create(input);

    assertThatIllegalStateException().isThrownBy(() -> inserter.insertVersion("v2", uri))
            .withMessage("Cannot insert version into '%s' at path segment index %d", uri.getRawPath(), index);
  }

  @Test
  void insertVersionViaPathRejectsOpaqueUri() {
    ApiVersionInserter inserter = ApiVersionInserter.forPathSegment(0);
    URI uri = URI.create("mailto:user@example.com");

    assertThatIllegalArgumentException().isThrownBy(() -> inserter.insertVersion("v2", uri))
            .withMessageContaining("opaque URI");
  }

  @Test
  void insertVersionViaPathAndQueryParam() {
    ApiVersionInserter inserter = ApiVersionInserter.builder().usePathSegment(1).useQueryParam("version").build();
    URI uri = URI.create("https://example.com/api//users/?version=v1&q=%20#detail");

    URI result = inserter.insertVersion("v2", uri);

    assertThat(result.toString()).isEqualTo("https://example.com/api/v2/users/?version=v1&version=v2&q=%20#detail");
  }

  @Test
  void insertVersionViaQueryParamPreservesEncoding() {
    URI result = ApiVersionInserter.forQueryParam("version").insertVersion("1", URI.create("/path?q=%20"));
    assertThat(result.toString()).isEqualTo("/path?q=%20&version=1");
  }

}
