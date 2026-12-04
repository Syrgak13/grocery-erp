package kg.groceryerp.users.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code PUT /users/{id}}: меняется только имя (API.md §5.2); логин и роль неизменны. */
public record RenameStaffRequest(@NotBlank @Size(max = 100) String fullName) {
}
