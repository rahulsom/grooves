---- MODULE AggregationHistory ----
EXTENDS Integers, FiniteSets, Sequences

\* Two members contribute events at cutoffs 1 through 5. At cutoff 3 an
\* ordinary change, revert, or import arrives. At cutoff 5 the revert or
\* import can itself be undone. Cutoffs 2 and 4 bracket the unsafe change
\* with normal deltas in the same suffix.
VARIABLES actions, membership, cutoffs, step, total, totals, done

Members == {1, 2}
vars == <<actions, membership, cutoffs, step, total, totals, done>>
Mask(members) == (IF 1 \in members THEN 1 ELSE 0) + (IF 2 \in members THEN 2 ELSE 0)
MembersAt(index) == {m \in Members : (membership[index] \div m) % 2 = 1}

\* The cold oracle interprets the full contribution history.
Contribution(m, at) ==
    LET special == actions[m]
        reverted == special = 1 /\ at \in 3..4
        merged == special = 2 /\ at \in 3..4
    IN (IF at >= 1 /\ ~reverted THEN 2 * m ELSE 0)
       + (IF at >= 2 THEN m ELSE 0)
       + (IF at >= 3 /\ special = 0 THEN -m ELSE 0)
       + (IF merged THEN 5 * m ELSE 0)
       + (IF at >= 4 THEN 3 * m ELSE 0)
       + (IF at >= 5 /\ special = 0 THEN m ELSE 0)

RECURSIVE Sum(_, _)
Sum(values, members) ==
    IF members = {} THEN 0
    ELSE LET m == CHOOSE member \in members : TRUE
         IN values[m] + Sum(values, members \ {m})

Cold(index) == Sum([m \in Members |-> Contribution(m, cutoffs[index])], MembersAt(index))
Between(first, last) == (first + 1)..last
Unsafe(m, window) == actions[m] # 0 /\ window \cap {3, 5} # {}
Delta(m, window) == (IF 2 \in window THEN m ELSE 0)
                    + (IF 3 \in window THEN -m ELSE 0)
                    + (IF 4 \in window THEN 3 * m ELSE 0)
                    + (IF 5 \in window THEN m ELSE 0)

Advance(old, new) ==
    LET first == cutoffs[old]
        last == cutoffs[new]
        oldMembers == MembersAt(old)
        newMembers == MembersAt(new)
        window == Between(first, last)
        common == oldMembers \cap newMembers
        replace == {m \in common : Unsafe(m, window)}
        removed == (oldMembers \ newMembers) \cup replace
        added == (newMembers \ oldMembers) \cup replace
    IN total
       - Sum([m \in Members |-> Contribution(m, first)], removed)
       + Sum([m \in Members |-> Contribution(m, last)], added)
       + Sum([m \in Members |-> Delta(m, window)], common \ replace)

Init ==
    /\ actions \in {<<a, b>> : a, b \in 0..2}
    /\ cutoffs \in {<<1, 4, 5>>, <<1, 1, 5>>, <<1, 2, 5>>}
    /\ membership \in {<<Mask(a), Mask(b), Mask(c)>> : a, b, c \in SUBSET Members}
    /\ step = 1
    /\ total = Cold(1)
    /\ totals = <<total>>
    /\ done = FALSE

Next ==
    /\ UNCHANGED <<actions, membership, cutoffs>>
    /\ IF step < Len(cutoffs)
       THEN /\ step' = step + 1
            /\ total' = Advance(step, step')
            /\ totals' = Append(totals, total')
            /\ done' = FALSE
       ELSE /\ done' = TRUE
            /\ UNCHANGED <<step, total, totals>>

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)
MatchesCold == \A i \in 1..step : totals[i] = Cold(i)
Completes == <>done

BindingTypeOK ==
    /\ actions \in Seq(Int)
    /\ membership \in Seq(Int)
    /\ cutoffs \in Seq(Int)
    /\ totals \in Seq(Int)
    /\ done \in BOOLEAN
====
