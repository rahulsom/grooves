package com.github.rahulsom.grooves;

import com.github.rahulsom.grooves.IncrementalAggregation.Change;
import com.github.rahulsom.grooves.IncrementalAggregation.Delta;
import com.github.rahulsom.grooves.IncrementalAggregation.Recompute;
import com.github.rahulsom.grooves.IncrementalAggregation.Source;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

final class IncrementalAggregationFixture {
    record Employee(int id) {}

    private record EmployeeEvent(int id, int employeeId, int at, EventType type, int amount, int targetId) {}

    private record MembershipEvent(int employeeId, int at, boolean joined) {}

    static final class EmployeeSnapshot {
        private final int employeeId;
        private int version;
        private int total;

        EmployeeSnapshot(int employeeId, int version, int total) {
            this.employeeId = employeeId;
            this.version = version;
            this.total = total;
        }
    }

    private final List<EmployeeEvent> events = List.of(
            new EmployeeEvent(1, 10, 1, EventType.Normal, 100, 0),
            new EmployeeEvent(2, 20, 1, EventType.Normal, 200, 0),
            new EmployeeEvent(3, 10, 2, EventType.Normal, 25, 0),
            new EmployeeEvent(4, 20, 2, EventType.Normal, 40, 0),
            new EmployeeEvent(5, 20, 3, EventType.Revert, 0, 4),
            new EmployeeEvent(6, 30, 3, EventType.Normal, 75, 0));
    private final List<MembershipEvent> membershipEvents = List.of(
            new MembershipEvent(10, 1, true),
            new MembershipEvent(20, 1, true),
            new MembershipEvent(10, 3, false),
            new MembershipEvent(30, 3, true));
    private final List<Set<Integer>> eventReads = new ArrayList<>();
    private final List<String> snapshotReads = new ArrayList<>();
    private final GroovesQuery<Employee, Integer, EmployeeSnapshot> employeeQuery = createEmployeeQuery();
    private final IncrementalAggregation<Employee, Integer, Integer> rollup =
            new IncrementalAggregation<>(createSource());

    IncrementalAggregation<Employee, Integer, Integer> rollup() {
        return rollup;
    }

    Set<Employee> membersAt(int at) {
        var members = new HashSet<Employee>();
        membershipEvents.stream()
                .filter(event -> event.at() <= at)
                .sorted(Comparator.comparingInt(MembershipEvent::at))
                .forEach(event -> {
                    var employee = new Employee(event.employeeId());
                    if (event.joined()) {
                        members.add(employee);
                    } else {
                        members.remove(employee);
                    }
                });
        return Set.copyOf(members);
    }

    int fullRollup(int at) {
        return membersAt(at).stream()
                .mapToInt(employee -> employeeQuery.computeSnapshot(employee, at).total)
                .sum();
    }

    List<Set<Integer>> eventReads() {
        return eventReads;
    }

    List<String> snapshotReads() {
        return snapshotReads;
    }

    private Source<Employee, Integer, Integer> createSource() {
        return new Source<>() {
            @Override
            public Integer zero() {
                return 0;
            }

            @Override
            public Integer add(Integer left, Integer right) {
                return left + right;
            }

            @Override
            public Integer subtract(Integer left, Integer right) {
                return left - right;
            }

            @Override
            public Integer contribution(Employee employee, Integer at) {
                snapshotReads.add("%d@%d".formatted(employee.id(), at));
                return employeeQuery.computeSnapshot(employee, at).total;
            }

            @Override
            public Stream<Change<Employee, Integer>> changes(Set<Employee> employees, Integer after, Integer through) {
                var employeeIds = employees.stream().map(Employee::id).collect(java.util.stream.Collectors.toSet());
                eventReads.add(Set.copyOf(employeeIds));
                return events.stream()
                        .filter(event -> employeeIds.contains(event.employeeId()))
                        .filter(event -> event.at() > after && event.at() <= through)
                        .sorted(Comparator.comparingInt(EmployeeEvent::at))
                        .<Change<Employee, Integer>>map(event -> event.type() == EventType.Revert
                                ? new Recompute<>(new Employee(event.employeeId()))
                                : new Delta<>(new Employee(event.employeeId()), event.amount()));
            }
        };
    }

    private GroovesQuery<Employee, Integer, EmployeeSnapshot> createEmployeeQuery() {
        return GroovesQueryBuilder.<Employee, Integer, EmployeeSnapshot, EmployeeEvent, Integer>builder()
                .snapshotProvider((employee, at) -> null)
                .emptySnapshotProvider(employee -> new EmployeeSnapshot(employee.id(), 0, 0))
                .eventsProvider((employees, at, snapshot) -> events.stream()
                        .filter(event -> employees.stream().anyMatch(employee -> employee.id() == event.employeeId()))
                        .filter(event -> at == null || event.at() <= at)
                        .filter(event -> event.at() > snapshot.version)
                        .sorted(Comparator.comparingInt(EmployeeEvent::at)))
                .exceptionHandler((exception, snapshot, event) -> EventApplyOutcome.CONTINUE)
                .eventHandler((event, snapshot) -> {
                    snapshot.total += event.amount();
                    return EventApplyOutcome.CONTINUE;
                })
                .eventClassifier(EmployeeEvent::type)
                .eventVersionProvider(EmployeeEvent::at)
                .applyMoreEventsPredicate(snapshot -> true)
                .deprecator((snapshot, event) -> {})
                .snapshotVersionSetter((snapshot, version) -> snapshot.version = version)
                .deprecatedByProvider(event -> new DeprecatedByResult<>(new Employee(event.employeeId()), event.id()))
                .revertedEventProvider(event -> events.stream()
                        .filter(candidate -> candidate.id() == event.targetId())
                        .findFirst()
                        .orElse(null))
                .eventIdProvider(EmployeeEvent::id)
                .build()
                .toQuery();
    }
}
