package cloud.debraighter.spring.slim.shop;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.shop.Shop;
import cloud.debraighter.hexagon.shop.ShopBindings;
import cloud.debraighter.hexagon.spring.WovenResources;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

@Component
class ShopRules implements Aspect {
  @Override
  public void register(Registry registry) {
    Shop.register(registry);
  }

  @Bean
  SmartInitializingSingleton checkDurationRule(WovenResources resources) {
    return () -> ShopBindings.check(resources.byPath());
  }
}
