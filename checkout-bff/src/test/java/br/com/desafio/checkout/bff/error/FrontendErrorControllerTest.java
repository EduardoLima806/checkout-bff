package br.com.desafio.checkout.bff.error;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class FrontendErrorControllerTest {

  private final FrontendErrorController controller =
      new FrontendErrorController(new ErrorResponseFactory(ErrorResponseFactoryTest.bundle()));

  @Test
  void clientErrorsOutsideSpringMvcBecomeInvalidRequest() {
    ResponseEntity<ErrorResponse> response = controller.error(requestWithStatus(404));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().errorCode()).isEqualTo("INVALID_REQUEST");
  }

  @Test
  void serverErrorsOutsideSpringMvcBecomeUnexpectedError() {
    MockHttpServletRequest request = requestWithStatus(500);
    request.setAttribute(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("filtro"));

    ResponseEntity<ErrorResponse> response = controller.error(request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(response.getBody().errorCode()).isEqualTo("UNEXPECTED_ERROR");
  }

  @Test
  void missingOrUnknownStatusIsTreatedAsUnexpectedError() {
    assertThat(controller.error(new MockHttpServletRequest()).getBody().errorCode())
        .isEqualTo("UNEXPECTED_ERROR");
    assertThat(controller.error(requestWithStatus(999)).getBody().errorCode())
        .isEqualTo("UNEXPECTED_ERROR");
  }

  private static MockHttpServletRequest requestWithStatus(int status) {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/error");
    request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status);
    return request;
  }
}
