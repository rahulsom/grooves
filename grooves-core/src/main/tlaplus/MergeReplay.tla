---- MODULE MergeReplay ----
EXTENDS Integers, Sequences

\* A single merge with reciprocal markers at the same version. The query starts
\* at the source aggregate with an empty or known merge-free snapshot. The store
\* may hold a target snapshot from before the merge or at the merge itself. Each other version
\* has at most one normal event, possibly belonging to an unrelated aggregate.
CONSTANT MaxVersion
VARIABLES owners, mergeVersion, queryVersion, followRedirect, cacheThrough, sourceCacheThrough, events,
          resultAggregate, resultVersion, redirected, applied, deprecated, done

vars == <<owners, mergeVersion, queryVersion, followRedirect, cacheThrough, sourceCacheThrough, events,
          resultAggregate, resultVersion, redirected, applied, deprecated, done>>

Source == 1
Target == 2
Unrelated == 3
DeprecatedBy == MaxVersion + 1
Deprecates == MaxVersion + 2

EventVersion(event) == IF event <= MaxVersion THEN event ELSE mergeVersion

NormalEvents(aggregates, through) ==
    SelectSeq([v \in 1..through |-> v], LAMBDA v : owners[v] \in aggregates)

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

Contains(stream, event) == \E i \in DOMAIN stream : stream[i] = event

Init ==
    /\ mergeVersion \in 3..(MaxVersion - 1)
    /\ owners \in [(1..MaxVersion) -> {0, Source, Target, Unrelated}]
    /\ owners[mergeVersion] = 0
    /\ \A aggregate \in {Source, Target} :
           \E i \in 1..(mergeVersion - 1) : owners[i] = aggregate
    /\ queryVersion \in 1..MaxVersion
    /\ sourceCacheThrough \in {0} \cup
           {v \in 1..(mergeVersion - 1) : owners[v] = Source /\ v <= queryVersion}
    /\ LET history == ReadEvents({Source}, queryVersion)
           suffix == SelectSeq(history, LAMBDA e : EventVersion(e) > sourceCacheThrough)
           rebuild == Contains(suffix, DeprecatedBy)
           cachedThrough == IF rebuild THEN 0 ELSE sourceCacheThrough
       IN /\ events = (IF rebuild THEN history ELSE suffix)
          /\ resultVersion = cachedThrough
          /\ applied = NormalEvents({Source}, cachedThrough)
    /\ followRedirect \in BOOLEAN
    /\ cacheThrough \in
           IF followRedirect /\ queryVersion >= mergeVersion
           THEN {0, mergeVersion} \cup {v \in 1..(mergeVersion - 1) : owners[v] = Target}
           ELSE {0}
    /\ resultAggregate = Source
    /\ redirected = FALSE
    /\ deprecated = FALSE
    /\ done = FALSE

ReturnRedirect ==
    /\ redirected' = TRUE
    /\ resultAggregate' = Target
    /\ resultVersion' = EventVersion(Deprecates)
    /\ done' = TRUE
    /\ UNCHANGED <<events, applied, deprecated>>

FollowRedirect ==
    \* The target cache may cover only target events. Replay both histories.
    /\ events' = ReadEvents({Source, Target}, queryVersion)
    /\ resultAggregate' = Target
    /\ UNCHANGED <<resultVersion, redirected, applied, deprecated, done>>

ApplyEvents ==
    /\ deprecated' = Contains(events, Deprecates)
    /\ applied' = applied \o SelectSeq(events, LAMBDA e : e # Deprecates /\ e # DeprecatedBy)
    /\ resultVersion' = IF events = <<>> THEN resultVersion ELSE EventVersion(events[Len(events)])
    /\ done' = TRUE
    /\ UNCHANGED <<resultAggregate, redirected, events>>

Next ==
    /\ UNCHANGED <<owners, mergeVersion, queryVersion, followRedirect, cacheThrough, sourceCacheThrough>>
    /\ IF done THEN UNCHANGED vars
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

\* Every cache choice must match the uncached result through the requested version.
SnapshotMatchesHistory ==
    done /\ ~redirected =>
        IF queryVersion < mergeVersion
        THEN LET expected == NormalEvents({Source}, queryVersion)
             IN /\ resultAggregate = Source
                /\ applied = expected
                /\ resultVersion = (IF expected = <<>> THEN 0 ELSE expected[Len(expected)])
                /\ ~deprecated
        ELSE LET expected == NormalEvents({Source, Target}, queryVersion)
                 lastNormal == expected[Len(expected)]
             IN /\ resultAggregate = Target
                /\ applied = expected
                /\ resultVersion = (IF lastNormal > mergeVersion THEN lastNormal ELSE mergeVersion)
                /\ deprecated

\* Fields exported to the Java conformance test.
BindingTypeOK ==
    /\ owners \in Seq(Int)
    /\ mergeVersion \in Int
    /\ queryVersion \in Int
    /\ followRedirect \in BOOLEAN
    /\ cacheThrough \in Int
    /\ sourceCacheThrough \in Int
    /\ resultAggregate \in Int
    /\ resultVersion \in Int
    /\ redirected \in BOOLEAN
    /\ applied \in Seq(Int)
    /\ deprecated \in BOOLEAN
    /\ done \in BOOLEAN
====
