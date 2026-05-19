package com.aegiscapital.exception;

// Re-export all exceptions with public visibility so they are usable
// across the com.aegiscapital package hierarchy.

public class AccountNotFoundException extends RuntimeException {
    public AccountNotFoundException(String message) { super(message); }
}
