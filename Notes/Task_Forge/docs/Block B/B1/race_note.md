RUNNING -> SUCCEEDED vs RUNNING -> CANCELLED 
at the same moment: one wins 
see B6 @Version

QUEUED -> RUNNING vs QUEUED -> CANCELLED


Read, check, then write (the general race behind all of them)
like any two threads read the same job
both can see queued and both of them change to running
also with attempts: both can do 1 at the last minute


also until a job is commited
a job canot be seen by other worker
so other worker cannot see the job
and the job never runs



### Things that look like races but are not

A GET while a job changes status. 
    The reader sees either the old or the new committed value, 
    never a half-written one. That is normal and fine.

kill -9 mid-job. 
    This is a crash, not a race. Nobody is competing. 
    The job is just abandoned. 
    That is your Deliberate Failure and the reason for Block C.

Row changed but the event row was not written. 
    This is also a crash gap, not a race. 
    Putting both writes in one transaction (B4) closes it.

    