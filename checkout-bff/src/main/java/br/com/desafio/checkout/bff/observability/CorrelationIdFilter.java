package br.com.desafio.checkout.bff.observability;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Identificador de correlação de cada requisição (PRD RF-43).
 *
 * <ul>
 *   <li>Aceita o header {@code X-Correlation-Id} do cliente ou gera um UUID.
 *   <li>Devolve o valor no mesmo header da resposta, inclusive em erros.
 *   <li>Põe o valor no MDC ({@code correlationId}) e no atributo {@link #ATTRIBUTE} da requisição,
 *       de onde o checkout o leva ao evento de pagamento e ao listener.
 * </ul>
 *
 * <p>O valor do cliente só é aceito com até 64 caracteres de um alfabeto seguro ({@code
 * [A-Za-z0-9._:-]}): o header vai para o log e para a mensagem, e não pode injetar linhas, JSON ou
 * dados arbitrários. Fora disso, um novo id é gerado.
 *
 * <p>Roda antes de todos os filtros (inclusive o de observation do Spring), também no dispatch de
 * erro, para que nenhum log da requisição saia sem o {@code correlationId}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter extends OncePerRequestFilter {

  public static final String HEADER = "X-Correlation-Id";

  /** Atributo da requisição com o id em uso; constante para uso em {@code @RequestAttribute}. */
  public static final String ATTRIBUTE = "checkout.correlationId";

  private static final Pattern ACCEPTED = Pattern.compile("[A-Za-z0-9._:-]{1,64}");

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    String correlationId = resolve(request);
    request.setAttribute(ATTRIBUTE, correlationId);
    response.setHeader(HEADER, correlationId);
    String previous = MDC.get(LogContext.CORRELATION_ID);
    MDC.put(LogContext.CORRELATION_ID, correlationId);
    try {
      chain.doFilter(request, response);
    } finally {
      MDC.remove(LogContext.CART_ID);
      if (previous == null) {
        MDC.remove(LogContext.CORRELATION_ID);
      } else {
        MDC.put(LogContext.CORRELATION_ID, previous);
      }
    }
  }

  /** O dispatch de erro ({@code /error}) mantém o id da requisição original. */
  @Override
  protected boolean shouldNotFilterErrorDispatch() {
    return false;
  }

  private static String resolve(HttpServletRequest request) {
    if (request.getAttribute(ATTRIBUTE) instanceof String existing) {
      return existing;
    }
    String header = request.getHeader(HEADER);
    if (header != null && ACCEPTED.matcher(header).matches()) {
      return header;
    }
    return UUID.randomUUID().toString();
  }
}
