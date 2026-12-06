package com.cloudcost.service;

import com.cloudcost.dto.BudgetRequest;
import com.cloudcost.model.Budget;
import com.cloudcost.repository.BudgetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;

@Service
public class BudgetService {
    private final BudgetRepository repository;

    public BudgetService(BudgetRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<Budget> findAll() {
        return repository.findAll();
    }

    @Transactional
    public Budget create(BudgetRequest request) {
        return repository.save(new Budget(request.name().trim(), request.monthlyLimit(),
            request.currency().toUpperCase(Locale.ROOT)));
    }

    @Transactional
    public Budget update(long id, BudgetRequest request) {
        Budget budget = repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Budget", id));
        budget.update(request.name().trim(), request.monthlyLimit(), request.currency().toUpperCase(Locale.ROOT));
        return repository.save(budget);
    }

    @Transactional
    public void delete(long id) {
        if (!repository.existsById(id)) throw new ResourceNotFoundException("Budget", id);
        repository.deleteById(id);
    }
}
