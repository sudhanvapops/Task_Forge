### Also Writes

meaning when a state transtion happens
what made it transition 
that i have to write in this


decide what data each arrow records

Your state machine says which moves are legal. 
These columns record the facts around each move: 
    when it happened, 
    how many times, 
    and why it failed.


### WHy

cause for example when delivring a parcel 
if it said deliverd its not enough
we want to know further details like:
    when it started
    when it fishied
    when failed why? (no body was home when delivered)
    how many times dleivery attempted

similer for the job


They are a snapshot of the latest facts about one job
it overwrites previous 

The real log is the job_events table from B2. It adds one row per transition (QUEUED -> RUNNING at 10:00:01, RUNNING -> DEAD at 10:00:05). It never overwrites anything.

Snapshot Answers: 
    What is true about the job now
    in one cheap lookup

History:
    what happend to it in order


in Block D, 
    a job may run three times. 
    last_error will only hold the third failure, 
    and job_events will hold all three.


### Each Column

A column that is empty until something happens (NULL)
attempts
started_at
finished_at
last_error


NULL means "not yet"
started_at: NULL: Not stareted
finished_at: NULL: Not finshied


attempts:
    how many times a worker started this job
    new job attempt: 0
    Queued -> Running: 1
    by usig this we can tell:
        a job that is never runned
        and a job that is rune and put backed


started_at:
    while teh job is queue: NULL
    when Q -> R: time (INSTANT)/psql: timestampz

finished_at:
    the job when it reached finished 
    when R -> Succeeded | R -> Dead: time (INSTANT)/psql: timestampz
    while the job is queue or running : NULL

created_at:
    this will give two mesurments:
        wait_time: started_at - created_at
        run_time: finished_at - started_at

    Block H of your roadmap will report these as metrics


last_error:
    text_explaining why a job failed
    it is NULL until a job is failed
    set on: R -> D
    without this we hav t serch the srver logs to find out why
