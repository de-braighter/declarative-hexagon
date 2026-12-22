package cloud.debraighter.spring.readable.shop.currencies;

import cloud.debraighter.spring.readable.shop.Page;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Replaces the repository for currencies. The contract offers reading only. */
@Component
class FixedCurrencies implements CurrencyRepository {
  private static final List<Currency> CURRENCIES =
      List.of(new Currency("CHF", "Swiss franc"), new Currency("EUR", "Euro"));

  @Override
  public Page<Currency> findAll() {
    return new Page<>(CURRENCIES, CURRENCIES.size());
  }

  @Override
  public Optional<Currency> find(String id) {
    return CURRENCIES.stream().filter(currency -> currency.id().equals(id)).findFirst();
  }
}
