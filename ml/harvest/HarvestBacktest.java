package com.yourco.agro.monitoring;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.time.LocalDate;
import java.util.HashMap;

public final class HarvestBacktest {
  private HarvestBacktest() {}

  public static void main(String[] args) throws IOException {
    // Each input line is one farm's origin Monday and 104 observations, newest first.
    try (var reader = new BufferedReader(new InputStreamReader(System.in))) {
      String line;
      while ((line = reader.readLine()) != null) {
        var fields = line.split(",");
        var monday = LocalDate.parse(fields[0]);
        var history = new HashMap<LocalDate, Double>();
        for (int i = 1; i < fields.length; i++) {
          history.put(monday.minusWeeks(i - 1), Double.parseDouble(fields[i]));
        }
        var response = HarvestForecaster.forecast(1L, "Banano", "S1", monday.plusDays(6), history);
        System.out.println(response.weeks().get(6).quantity());
      }
    }
  }
}
