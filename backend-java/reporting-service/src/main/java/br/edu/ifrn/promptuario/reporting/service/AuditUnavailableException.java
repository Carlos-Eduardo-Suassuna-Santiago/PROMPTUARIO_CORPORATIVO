package br.edu.ifrn.promptuario.reporting.service;

public class AuditUnavailableException extends RuntimeException {
    public AuditUnavailableException(String source, Throwable cause) {
        super("Audit data source unavailable: " + source, cause);
    }
}
