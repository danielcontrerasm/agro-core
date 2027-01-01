package com.yourco.agro.finances;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static com.yourco.agro.finances.FinanceDtos.*;

@RestController
@RequestMapping("/api/v1/finances")
public class FinanceController {
  private final FinanceService finances;

  public FinanceController(FinanceService finances) { this.finances = finances; }

  @GetMapping
  public Month month(@RequestParam Long farmId, @RequestParam String month) {
    return finances.month(farmId, month);
  }

  @GetMapping("/report")
  public PeriodReport report(@RequestParam Long farmId, @RequestParam(required = false) LocalDate from,
                             @RequestParam(required = false) LocalDate until, @RequestParam(required = false) Long fieldId,
                             @RequestParam(required = false) Long blockId) {
    return finances.report(farmId, from, until, fieldId, blockId);
  }

  @PostMapping("/entries")
  @ResponseStatus(HttpStatus.CREATED)
  public Entry createEntry(@Valid @RequestBody CreateEntry request) {
    return finances.createEntry(request);
  }

  @PatchMapping("/entries/{id}")
  public Entry updateEntry(@PathVariable long id, @Valid @RequestBody UpdateEntry request) {
    return finances.updateEntry(id, request);
  }

  @GetMapping("/entries/{id}/corrections")
  public List<Correction> corrections(@PathVariable long id, @RequestParam Long farmId) {
    return finances.findCorrections(farmId, id);
  }

  @PutMapping("/budget")
  public Budget saveBudget(@Valid @RequestBody SaveBudget request) {
    return finances.saveBudget(request);
  }

  @ExceptionHandler(ResponseStatusException.class)
  public ProblemDetail requestError(ResponseStatusException error) {
    return ProblemDetail.forStatusAndDetail(error.getStatusCode(), error.getReason());
  }
}
