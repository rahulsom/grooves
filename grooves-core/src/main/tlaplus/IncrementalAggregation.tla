---- MODULE IncrementalAggregation ----
\* @formal.binding total int
\* @formal.binding done boolean

EXTENDS Integers, FiniteSets

\* Contributions are independently summable. An unsafe suffix (for example a
\* revert crossing the cache boundary) must be replaced by two snapshots.
CONSTANT Members
VARIABLES oldMembers, newMembers, oldValue, newValue, delta, unsafe,
          pending, total, done

vars == <<oldMembers, newMembers, oldValue, newValue, delta, unsafe,
          pending, total, done>>

RECURSIVE Sum(_, _)
Sum(values, members) ==
    IF members = {} THEN 0
    ELSE LET member == CHOOSE m \in members : TRUE
         IN values[member] + Sum(values, members \ {member})

Init ==
    /\ oldMembers \in SUBSET Members
    /\ newMembers \in SUBSET Members
    /\ oldValue \in [Members -> -1..1]
    /\ newValue \in [Members -> -1..1]
    /\ unsafe \in SUBSET (oldMembers \cap newMembers)
    /\ delta \in [Members -> -2..2]
    /\ \A m \in (oldMembers \cap newMembers) \ unsafe :
           delta[m] = newValue[m] - oldValue[m]
    /\ pending = oldMembers \cup newMembers
    /\ total = Sum(oldValue, oldMembers)
    /\ done = FALSE

Process ==
    /\ pending # {}
    /\ \E m \in pending :
        /\ total' = total +
            IF m \notin newMembers THEN -oldValue[m]
            ELSE IF m \notin oldMembers THEN newValue[m]
            ELSE IF m \in unsafe THEN newValue[m] - oldValue[m]
            ELSE delta[m]
        /\ pending' = pending \ {m}
    /\ UNCHANGED done

Finish ==
    /\ pending = {}
    /\ done' = TRUE
    /\ UNCHANGED <<pending, total>>

Next ==
    \/ /\ ~done
       /\ (Process \/ Finish)
       /\ UNCHANGED <<oldMembers, newMembers, oldValue, newValue, delta, unsafe>>
    \/ /\ done
       /\ UNCHANGED vars

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)

AggregationMatchesSnapshots == done => total = Sum(newValue, newMembers)
AggregationCompletes == <>done
====
