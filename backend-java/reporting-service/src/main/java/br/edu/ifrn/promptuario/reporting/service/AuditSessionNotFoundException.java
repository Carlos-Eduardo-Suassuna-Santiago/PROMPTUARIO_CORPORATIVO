package br.edu.ifrn.promptuario.reporting.service;

public class AuditSessionNotFoundException extends RuntimeException {
    public AuditSessionNotFoundException() {
        super("Sessão de auditoria não encontrada.");
    }
}
