package kg.groceryerp.users.application;

import java.util.List;

/** Список сотрудников и счётчик «4 из 10 учётных записей» (P21, CON-008). */
public record StaffList(List<StaffMember> items, long activeCount, int activeLimit) {
}
