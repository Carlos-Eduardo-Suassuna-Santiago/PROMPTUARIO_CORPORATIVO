package br.edu.ifrn.promptuario.iam.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record ProfessionalNameDTO(String id, @JsonProperty("full_name") String fullName) {}
