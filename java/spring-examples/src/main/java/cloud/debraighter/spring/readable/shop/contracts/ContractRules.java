package cloud.debraighter.spring.readable.shop.contracts;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class ContractRules implements LimitDuration {
  @Override
  public Contract apply(Contract contract) {
    if (contract.months() > 60) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "A contract runs for at most 60 months");
    }
    return contract;
  }
}
