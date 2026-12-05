package br.edu.ifrn.promptuario.reporting.web;

public class AuditForbiddenException extends RuntimeException {
    public AuditForbiddenException() {
        super("Acesso restrito à auditoria.");
    }
}
