package com.yourco.agro;

import static org.assertj.core.api.Assertions.assertThat;

import com.yourco.agro.config.ValidationConfig;
import com.yourco.agro.farm.FarmBusinessDate;
import jakarta.validation.Validator;
import jakarta.validation.constraints.FutureOrPresent;
import jakarta.validation.constraints.PastOrPresent;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ValidationConfigTest {
  private final TimeZone originalZone = TimeZone.getDefault();

  private record Work(@FutureOrPresent LocalDate plannedOn, @PastOrPresent LocalDate executedOn) {}

  @AfterEach
  void restoreZone() {
    TimeZone.setDefault(originalZone);
  }

  // At any hour, at least one of these zones is on a different day than Colombia.
  @ParameterizedTest
  @ValueSource(strings = {"Pacific/Kiritimati", "Etc/GMT+12"})
  void dateValidationFollowsTheColombianDayInAnyServerZone(String serverZone) {
    TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of(serverZone)));
    new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
      .withUserConfiguration(ValidationConfig.class).run(context -> {
        var validator = context.getBean(Validator.class);
        var today = FarmBusinessDate.today();
        assertThat(validator.validate(new Work(today, today))).isEmpty();
        assertThat(validator.validate(new Work(today.minusDays(1), today.plusDays(1)))).hasSize(2);
      });
  }
}
