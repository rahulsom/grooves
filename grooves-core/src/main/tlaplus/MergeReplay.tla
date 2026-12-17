---- MODULE MergeReplay ----
EXTENDS Integers, Sequences

\* A single merge with reciprocal markers at the same version. The query starts
\* at the source aggregate with an empty snapshot. Each other version has at
\* most one normal event, possibly belonging to an unrelated aggregate.
CONSTANT MaxVersion
VARIABLES owners, mergeVersion, queryVersion, followRedirect, events,
          resultAggregate, resultVersion, redirected, applied, deprecated, done

vars == <<owners, mergeVersion, queryVersion, followRedirect, events,
          resultAggregate, resultVersion, redirected, applied, deprecated, done>>

Source == 1
Target == 2
Unrelated == 3
DeprecatedBy == MaxVersion + 1
Deprecates == MaxVersion + 2

EventVersion(event) == IF event <= MaxVersion THEN event ELSE mergeVersion

RECURSIVE ReadEvents(_, _)
ReadEvents(aggregates, through) ==
    IF through = 0 THEN <<>>
    ELSE
        LET prefix == ReadEvents(aggregates, through - 1)
        IN IF through = mergeVersion
           THEN prefix \o
                (IF Source \in aggregates THEN <<DeprecatedBy>> ELSE <<>>) \o
                (IF Target \in aggregates THEN <<Deprecates>> ELSE <<>>)
           ELSE IF owners[through] \in aggregates THEN Append(prefix, through)
                ELSE prefix

Init ==
    /\ mergeVersion \in 3..(MaxVersion - 1)
    /\ owners \in [(1..MaxVersion) -> {0, Source, Target, Unrelated}]
    /\ owners[mergeVersion] = 0
    /\ \A aggregate \in {Source, Target} :
           \E i \in 1..(mergeVersion - 1) : owners[i] = aggregate
    /\ queryVersion \in 1..MaxVersion
    /\ events = ReadEvents({Source}, queryVersion)
    /\ events # <<>>
    /\ followRedirect \in BOOLEAN
    /\ resultAggregate = Source
    /\ resultVersion = 0
    /\ redirected = FALSE
    /\ applied = <<>>
    /\ deprecated = FALSE
    /\ done = FALSE

Contains(stream, event) == \E i \in DOMAIN stream : stream[i] = event

ReturnRedirect ==
    /\ redirected' = TRUE
    /\ resultAggregate' = Target
    /\ resultVersion' = EventVersion(Deprecates)
    /\ done' = TRUE
    /\ UNCHANGED <<events, applied, deprecated>>

FollowRedirect ==
    /\ events' = ReadEvents({Source, Target}, EventVersion(Deprecates))
    /\ resultAggregate' = Target
    /\ UNCHANGED <<resultVersion, redirected, applied, deprecated, done>>

ApplyEvents ==
    /\ deprecated' = Contains(events, Deprecates)
    /\ applied' = IF deprecated'
                  THEN SelectSeq(events, LAMBDA e : e # Deprecates /\ e # DeprecatedBy)
                  ELSE events
    /\ resultVersion' = EventVersion(events[Len(events)])
    /\ done' = TRUE
    /\ UNCHANGED <<resultAggregate, redirected, events>>

Next ==
    /\ UNCHANGED <<owners, mergeVersion, queryVersion, followRedirect>>
    /\ IF done THEN UNCHANGED <<events, resultAggregate, resultVersion, redirected, applied, deprecated, done>>
       ELSE IF Contains(events, DeprecatedBy) /\ ~Contains(events, Deprecates)
            THEN IF followRedirect THEN FollowRedirect ELSE ReturnRedirect
            ELSE ApplyEvents

Spec == Init /\ [][Next]_vars /\ WF_vars(Next)
QueryCompletes == <>done

RedirectMatchesMerge ==
    done =>
        /\ redirected = (queryVersion >= mergeVersion /\ ~followRedirect)
        /\ redirected => /\ resultAggregate = Target
                         /\ resultVersion = mergeVersion

NormalEvents(aggregates, through) ==
    SelectSeq([v \in 1..through |-> v], LAMBDA v : owners[v] \in aggregates)

SnapshotMatchesHistory ==
    done /\ ~redirected =>
        IF queryVersion < mergeVersion
        THEN LET expected == NormalEvents({Source}, queryVersion)
             IN /\ resultAggregate = Source
                /\ applied = expected
                /\ resultVersion = expected[Len(expected)]
                /\ ~deprecated
        ELSE /\ resultAggregate = Target
             /\ applied = NormalEvents({Source, Target}, mergeVersion)
             /\ resultVersion = mergeVersion
             /\ deprecated

\* Fields exported to the Java conformance test.
BindingTypeOK ==
    /\ owners \in Seq(Int)
    /\ mergeVersion \in Int
    /\ queryVersion \in Int
    /\ followRedirect \in BOOLEAN
    /\ resultAggregate \in Int
    /\ resultVersion \in Int
    /\ redirected \in BOOLEAN
    /\ applied \in Seq(Int)
    /\ deprecated \in BOOLEAN
    /\ done \in BOOLEAN
====
