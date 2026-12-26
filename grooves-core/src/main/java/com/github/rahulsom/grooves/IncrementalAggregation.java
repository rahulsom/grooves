package com.github.rahulsom.grooves;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

/**
 * Incrementally maintains a sum of independent member contributions, a form of
 * incremental view maintenance.
 *
 * <p>Cutoffs must belong to a single, totally ordered timeline shared by every member and
 * the membership query. The caller must read membership, events and contributions from a
 * consistent history that cannot later acquire events at or before a cached cutoff. The value
 * operations must form an abelian group and return new values without mutating their arguments.
 * A cached result must not be modified after it is created.
 *
 * @param <MemberT> member identifier type
 * @param <CutoffT> shared version or timestamp type
 * @param <ValueT> immutable aggregate value type
 */
public final class IncrementalAggregation<MemberT, CutoffT extends Comparable<? super CutoffT>, ValueT> {
    private final Source<MemberT, CutoffT, ValueT> source;

    /**
     * Creates an incremental aggregation using the supplied contribution and event operations.
     *
     * @param source aggregation operations
     */
    public IncrementalAggregation(Source<MemberT, CutoffT, ValueT> source) {
        this.source = Objects.requireNonNull(source);
    }

    /**
     * Computes an initial aggregate from member contributions at the inclusive cutoff.
     *
     * @param members members at the cutoff
     * @param at inclusive cutoff
     * @return a result suitable for subsequent updates
     */
    public Result<MemberT, CutoffT, ValueT> compute(Set<MemberT> members, CutoffT at) {
        var copy = Set.copyOf(members);
        Objects.requireNonNull(at);
        var value = source.zero();
        for (var member : copy) {
            value = source.add(value, source.contribution(member, at));
        }
        return new Result<>(copy, at, value);
    }

    /**
     * Updates a cached aggregate through the inclusive cutoff.
     *
     * <p>Removed members are subtracted at the old cutoff and added members are computed at
     * the new cutoff. Only members present at both cutoffs need their intervening events.
     * An unsafe member is recomputed at both cutoffs, rather than replaying its deltas.
     *
     * @param previous a correct result from the same source
     * @param members members at the new cutoff
     * @param at inclusive new cutoff, not earlier than the previous cutoff
     * @return updated result
     */
    @Contract("_, _, _ -> new")
    @NotNull
    public Result<MemberT, CutoffT, ValueT> advance(
            Result<MemberT, CutoffT, ValueT> previous, Set<MemberT> members, CutoffT at) {
        Objects.requireNonNull(previous);
        Objects.requireNonNull(at);
        Objects.requireNonNull(members);
        var current = Set.copyOf(members);
        int comparison = at.compareTo(previous.at());
        if (comparison < 0) {
            throw new IllegalArgumentException("The new cutoff must not precede the cached cutoff");
        }

        var common = new HashSet<>(previous.members());
        common.retainAll(current);
        var deltas = new HashMap<MemberT, ValueT>();
        var unsafe = new HashSet<MemberT>();
        collectMemberChanges(previous, at, comparison, common, unsafe, deltas);

        var valueAfterRemovingObsolete = subtractObsoleteContributions(previous, current, unsafe, previous.value());
        var valueAfterAddingCurrent =
                addCurrentContributions(previous, at, current, unsafe, valueAfterRemovingObsolete);
        var finalValue = applyMemberDeltas(deltas, valueAfterAddingCurrent);
        return new Result<>(current, at, finalValue);
    }

    /**
     * Applies the collected additive delta for each affected member.
     *
     * @param deltas additive changes keyed by member
     * @param value aggregate value before applying the deltas
     * @return aggregate value with all member deltas applied
     */
    private ValueT applyMemberDeltas(HashMap<MemberT, ValueT> deltas, ValueT value) {
        for (var delta : deltas.values()) {
            value = source.add(value, delta);
        }
        return value;
    }

    /**
     * Adds the contributions of newly present members and unsafe members at the new cutoff.
     *
     * @param previous cached result
     * @param at new inclusive cutoff
     * @param current members present at the new cutoff
     * @param unsafe members whose old contributions must be recomputed
     * @param value aggregate value before adding contributions
     * @return aggregate value with the current contributions included
     */
    private ValueT addCurrentContributions(
            Result<MemberT, CutoffT, ValueT> previous,
            CutoffT at,
            Set<MemberT> current,
            HashSet<MemberT> unsafe,
            ValueT value) {
        for (var member : current) {
            if (!previous.members().contains(member) || unsafe.contains(member)) {
                value = source.add(value, source.contribution(member, at));
            }
        }
        return value;
    }

    /**
     * Removes contributions for members that left or must be recomputed.
     *
     * @param previous cached result
     * @param current members present at the new cutoff
     * @param unsafe members whose contributions must be recomputed
     * @param value aggregate value before removing contributions
     * @return aggregate value with obsolete previous contributions removed
     */
    private ValueT subtractObsoleteContributions(
            Result<MemberT, CutoffT, ValueT> previous, Set<MemberT> current, HashSet<MemberT> unsafe, ValueT value) {
        for (var member : previous.members()) {
            if (!current.contains(member) || unsafe.contains(member)) {
                value = source.subtract(value, source.contribution(member, previous.at()));
            }
        }
        return value;
    }

    /**
     * Collects additive member deltas and identifies members that require recomputation.
     *
     * @param previous cached result
     * @param at new inclusive cutoff
     * @param comparison result of comparing the new cutoff with the cached cutoff
     * @param common members present at both cutoffs
     * @param unsafe set populated with members that must be recomputed
     * @param deltas map populated with additive changes keyed by member
     */
    private void collectMemberChanges(
            Result<MemberT, CutoffT, ValueT> previous,
            CutoffT at,
            int comparison,
            Set<MemberT> common,
            Set<MemberT> unsafe,
            Map<MemberT, ValueT> deltas) {
        if (comparison > 0 && !common.isEmpty()) {
            try (var events = source.changes(Set.copyOf(common), previous.at(), at)) {
                events.forEachOrdered(change -> {
                    if (change == null || !common.contains(change.member())) {
                        throw new IllegalArgumentException("Change does not belong to a requested member");
                    }
                    if (change instanceof Recompute<?, ?>) {
                        unsafe.add(change.member());
                        deltas.remove(change.member());
                    } else if (change instanceof Delta<MemberT, ValueT>(MemberT member, ValueT value)
                            && !unsafe.contains(member)) {
                        deltas.merge(member, value, source::add);
                    }
                });
            }
        }
    }

    /**
     * A cached aggregate, its membership and its inclusive shared cutoff.
     *
     * @param members members represented by the value
     * @param at inclusive cutoff
     * @param value sum of member contributions
     * @param <MemberT> member identifier type
     * @param <CutoffT> shared cutoff type
     * @param <ValueT> immutable aggregate value type
     */
    public record Result<MemberT, CutoffT, ValueT>(Set<MemberT> members, CutoffT at, ValueT value) {
        public Result {
            members = Set.copyOf(members);
            Objects.requireNonNull(at);
            Objects.requireNonNull(value);
        }
    }

    /**
     * An event's additive effect, or a request to recompute its member.
     *
     * @param <MemberT> member identifier type
     * @param <ValueT> immutable aggregate value type
     */
    public sealed interface Change<MemberT, ValueT> permits Delta, Recompute {
        /**
         * Identifies the affected member.
         *
         * @return the member affected by this change
         */
        MemberT member();
    }

    /**
     * An additive event effect.
     *
     * @param member affected member
     * @param value contribution to add
     * @param <MemberT> member identifier type
     * @param <ValueT> immutable aggregate value type
     */
    public record Delta<MemberT, ValueT>(MemberT member, ValueT value) implements Change<MemberT, ValueT> {
        public Delta {
            Objects.requireNonNull(member);
            Objects.requireNonNull(value);
        }
    }

    /**
     * Indicates that the member's suffix cannot safely be reduced as deltas.
     *
     * @param member affected member
     * @param <MemberT> member identifier type
     * @param <ValueT> immutable aggregate value type
     */
    public record Recompute<MemberT, ValueT>(MemberT member) implements Change<MemberT, ValueT> {
        public Recompute {
            Objects.requireNonNull(member);
        }
    }

    /**
     * Supplies contributions and complete event changes from a consistent history.
     *
     * <p>For each requested member, changes must account for every event in the interval
     * (after, through]. Emit {@link Recompute} if deltas alone cannot reproduce that member's
     * contribution at the new cutoff, including reverts and merges when their effects cannot
     * be expressed as deltas. Changes in other aggregates that affect a requested member must
     * also be reported. Contributions must use the same redirect and membership semantics as
     * the aggregation. An event must be returned exactly once.
     *
     * @param <MemberT> member identifier type
     * @param <CutoffT> shared cutoff type
     * @param <ValueT> immutable aggregate value type
     */
    public interface Source<MemberT, CutoffT, ValueT> {
        /**
         * Provides the additive identity.
         *
         * @return the additive identity
         */
        ValueT zero();

        /**
         * Adds two values without modifying either.
         *
         * @param left first value
         * @param right second value
         * @return the sum of the two values
         */
        ValueT add(ValueT left, ValueT right);

        /**
         * Subtracts two values without modifying either.
         *
         * @param left value to subtract from
         * @param right value to subtract
         * @return the first value minus the second
         */
        ValueT subtract(ValueT left, ValueT right);

        /**
         * Computes a member's contribution.
         *
         * @param member member to query
         * @param at inclusive cutoff
         * @return the member's contribution at the cutoff
         */
        ValueT contribution(MemberT member, CutoffT at);

        /**
         * Returns event changes for the requested members after the first cutoff and through
         * the second cutoff. The stream is closed by the aggregation.
         *
         * @param members members to query
         * @param after exclusive lower cutoff
         * @param through inclusive upper cutoff
         * @return the complete stream of changes
         */
        Stream<Change<MemberT, ValueT>> changes(Set<MemberT> members, CutoffT after, CutoffT through);
    }
}
