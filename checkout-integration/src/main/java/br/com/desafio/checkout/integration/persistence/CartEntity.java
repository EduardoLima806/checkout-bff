package br.com.desafio.checkout.integration.persistence;

import br.com.desafio.checkout.core.domain.CartStatus;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Tabela {@code cart}. Visível só no pacote de persistência: o restante da aplicação enxerga apenas
 * o {@link br.com.desafio.checkout.core.domain.Cart} do domínio.
 *
 * <p>Itens e meios de pagamento são imutáveis depois da criação; só o {@code status} muda. As
 * coleções são {@code LAZY} para que o {@code SELECT ... FOR UPDATE} trave apenas a linha do
 * carrinho (sem outer join).
 */
@Entity
@Table(name = "cart")
class CartEntity {

  @Id private UUID id;

  @Enumerated(EnumType.STRING)
  @Column(name = "status", nullable = false, length = 16)
  private CartStatus status;

  @Column(name = "total_amount", nullable = false, precision = 10, scale = 2)
  private BigDecimal totalAmount;

  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(name = "currency", nullable = false, length = 3)
  private String currency;

  @Column(name = "created_at", nullable = false, updatable = false)
  private Instant createdAt;

  @Column(name = "expires_at", nullable = false, updatable = false)
  private Instant expiresAt;

  /** {@code null} enquanto não persistido: é assim que o Spring Data sabe que é um INSERT. */
  @Version
  @Column(name = "version", nullable = false)
  private Long version;

  @ElementCollection
  @CollectionTable(name = "cart_item", joinColumns = @JoinColumn(name = "cart_id"))
  @OrderColumn(name = "position")
  private List<CartItemEmbeddable> items = new ArrayList<>();

  @ElementCollection
  @CollectionTable(name = "cart_payment_method", joinColumns = @JoinColumn(name = "cart_id"))
  @OrderColumn(name = "position")
  @Column(name = "name", nullable = false, length = 64)
  private List<String> allowedMethods = new ArrayList<>();

  protected CartEntity() {}

  CartEntity(
      UUID id,
      CartStatus status,
      BigDecimal totalAmount,
      String currency,
      Instant createdAt,
      Instant expiresAt,
      List<CartItemEmbeddable> items,
      List<String> allowedMethods) {
    this.id = id;
    this.status = status;
    this.totalAmount = totalAmount;
    this.currency = currency;
    this.createdAt = createdAt;
    this.expiresAt = expiresAt;
    this.items = new ArrayList<>(items);
    this.allowedMethods = new ArrayList<>(allowedMethods);
  }

  void changeStatus(CartStatus newStatus) {
    this.status = newStatus;
  }

  UUID id() {
    return id;
  }

  CartStatus status() {
    return status;
  }

  BigDecimal totalAmount() {
    return totalAmount;
  }

  String currency() {
    return currency;
  }

  Instant createdAt() {
    return createdAt;
  }

  Instant expiresAt() {
    return expiresAt;
  }

  Long version() {
    return version;
  }

  List<CartItemEmbeddable> items() {
    return items;
  }

  List<String> allowedMethods() {
    return allowedMethods;
  }
}
