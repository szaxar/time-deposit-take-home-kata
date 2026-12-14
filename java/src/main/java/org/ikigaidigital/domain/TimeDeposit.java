package org.ikigaidigital.domain;

import java.time.LocalDate;

public class TimeDeposit {
    private int id;
    private String planType;
    private Double balance;
    private LocalDate openedDate;
    private LocalDate lastInterestAppliedDate;

    public TimeDeposit(int id, String planType, Double balance, LocalDate openedDate) {
        this(id, planType, balance, openedDate, null);
    }

    public TimeDeposit(int id, String planType, Double balance, LocalDate openedDate,
                       LocalDate lastInterestAppliedDate) {
        this.id = id;
        this.planType = planType;
        this.balance = balance;
        this.openedDate = openedDate;
        this.lastInterestAppliedDate = lastInterestAppliedDate;
    }

    public int getId() { return id; }

    public String getPlanType() {
        return planType;
    }

    public Double getBalance() {
        return balance;
    }

    public LocalDate getOpenedDate() {
        return openedDate;
    }

    public LocalDate getLastInterestAppliedDate() {
        return lastInterestAppliedDate;
    }

    public void setBalance(Double balance) {
        this.balance = balance;
    }

    public void setLastInterestAppliedDate(LocalDate lastInterestAppliedDate) {
        this.lastInterestAppliedDate = lastInterestAppliedDate;
    }
}
