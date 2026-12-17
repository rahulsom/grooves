---- MODULE ChainedMerge ----
EXTENDS Integers, Sequences

\* Start at A with an empty snapshot. A merges into B, then B merges into C.
\* Each pair has a common version on a shared timeline.
CONSTANTS LastVersion, AfterBothMerges
VARIABLES firstMerge, secondMerge, at, followRedirect, aggregates, events,
          resultAggregate, resultVersion, redirected, applied, deprecated, done

vars == <<firstMerge, secondMerge, at, followRedirect, aggregates, events,
          resultAggregate, resultVersion, redirected, applied, deprecated, done>>

A == 1
B == 2
C == 3
Id(aggregate, version) == 3 * (version - 1) + aggregate
Version(event) == (event + 2) \div 3
Owner(event) == event - 3 * (Version(event) - 1)

ALeaves == Id(A, firstMerge)
BAcquires == Id(B, firstMerge)
BLeaves == Id(B, secondMerge)
CAcquires == Id(C, secondMerge)

Read(owners, through) ==
    SelectSeq([e \in 1..(3 * through) |-> e], LAMBDA e : Owner(e) \in owners)

Init ==
    /\ firstMerge \in 2..(LastVersion - 2)
    /\ secondMerge \in (firstMerge + 1)..(LastVersion - 1)
    /\ at \in 1..LastVersion
    /\ followRedirect \in BOOLEAN
    /\ AfterBothMerges => (at >= secondMerge /\ followRedirect)
    /\ aggregates = {A}
    /\ events = Read(aggregates, at)
    /\ resultAggregate = A
    /\ resultVersion = 0
    /\ redirected = FALSE
    /\ applied = <<>>
    /\ deprecated = <<>>
    /\ done = FALSE

Has(event) == \E i \in DOMAIN events : events[i] = event
Converse(event) == IF event = ALeaves THEN BAcquires ELSE CAcquires
Pending == {e \in {ALeaves, BLeaves} : Has(e) /\ ~Has(Converse(e))}

ResolveRedirect ==
    LET cause == CHOOSE e \in Pending : \A other \in Pending : e <= other
        destination == Owner(Converse(cause))
        cutoff == Version(Converse(cause))
    IN /\ resultAggregate' = destination
       /\ IF followRedirect
          THEN /\ aggregates' = aggregates \cup {destination}
               /\ events' = Read(aggregates', cutoff)
               /\ UNCHANGED <<resultVersion, redirected, done>>
          ELSE /\ resultVersion' = cutoff
               /\ redirected' = TRUE
               /\ done' = TRUE
               /\ UNCHANGED <<aggregates, events>>
       /\ UNCHANGED <<applied, deprecated>>

Finish ==
    /\ applied' = SelectSeq(events, LAMBDA e : e \notin {ALeaves, BAcquires, BLeaves, CAcquires})
    /\ deprecated' = (IF Has(BAcquires) THEN <<A>> ELSE <<>>) \o
                      (IF Has(CAcquires) THEN <<B>> ELSE <<>>)
    /\ resultVersion' = Version(events[Len(events)])
    /\ done' = TRUE
    /\ UNCHANGED <<aggregates, events, resultAggregate, redirected>>

Next ==
    /\ UNCHANGED <<firstMerge, secondMerge, at, followRedirect>>
    /\ IF done THEN UNCHANGED vars
       ELSE IF Pending # {} THEN ResolveRedirect ELSE Finish

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)
QueryCompletes == <>done

CurrentRedirectBoundary ==
    done =>
        IF at < firstMerge
        THEN /\ ~redirected
             /\ resultAggregate = A
             /\ resultVersion = at
             /\ applied = [v \in 1..at |-> Id(A, v)]
             /\ deprecated = <<>>
        ELSE /\ resultAggregate = B
             /\ resultVersion = firstMerge
             /\ redirected = ~followRedirect
             /\ IF followRedirect
                THEN /\ applied = SelectSeq([e \in 1..(3 * (firstMerge - 1)) |-> e],
                                             LAMBDA e : Owner(e) # C)
                     /\ deprecated = <<A>>
                ELSE /\ applied = <<>>
                     /\ deprecated = <<>>

\* On a shared timeline, both merges are visible at the requested version.
\* This stronger expectation fails when automatic replay stops at the first merge.
ReachesFinalAggregate ==
    done /\ followRedirect /\ at >= secondMerge => ~redirected /\ resultAggregate = C

BindingTypeOK ==
    /\ firstMerge \in Int
    /\ secondMerge \in Int
    /\ at \in Int
    /\ followRedirect \in BOOLEAN
    /\ resultAggregate \in Int
    /\ resultVersion \in Int
    /\ redirected \in BOOLEAN
    /\ applied \in Seq(Int)
    /\ deprecated \in Seq(Int)
    /\ done \in BOOLEAN
====
