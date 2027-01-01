#define _GNU_SOURCE
#include <time.h>
#include <sys/time.h>
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
/* Method test only: moves the real-time clock of one process by the offset in SHIFT_FILE (ns). */
static int (*real)(clockid_t, struct timespec *);
static long long off(void){ static __thread long long last, at=-1; struct timespec m; real(CLOCK_MONOTONIC,&m);
  long long n=m.tv_sec*10+m.tv_nsec/100000000; if(n!=at){ at=n; FILE*f=fopen(getenv("SHIFT_FILE"),"r"); if(f){ if(fscanf(f,"%lld",&last)!=1){} fclose(f);} } return last; }
int clock_gettime(clockid_t c, struct timespec *t){ if(!real) real=dlsym(RTLD_NEXT,"clock_gettime"); int r=real(c,t);
  if(!r&&(c==CLOCK_REALTIME||c==CLOCK_REALTIME_COARSE)){ long long v=t->tv_sec*1000000000LL+t->tv_nsec+off(); t->tv_sec=v/1000000000; t->tv_nsec=v%1000000000; } return r; }
int gettimeofday(struct timeval *t, void *z){ struct timespec s; clock_gettime(CLOCK_REALTIME,&s); t->tv_sec=s.tv_sec; t->tv_usec=s.tv_nsec/1000; return 0; }
time_t time(time_t *o){ struct timespec s; clock_gettime(CLOCK_REALTIME,&s); if(o)*o=s.tv_sec; return s.tv_sec; }
