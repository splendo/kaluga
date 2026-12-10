// Spawn argv[1..] as its own TCC-responsible process, so TCC checks the
// tool's own grant instead of whatever launched it (ssh, an agent, a CI runner).
#include <spawn.h>
#include <stdio.h>
#include <sys/wait.h>

extern char **environ;
int responsibility_spawnattrs_setdisclaim(posix_spawnattr_t *attrs, int disclaim);

int main(int argc, char **argv) {
    if (argc < 2) { fprintf(stderr, "usage: disclaim cmd [args]\n"); return 64; }
    posix_spawnattr_t attr;
    posix_spawnattr_init(&attr);
    responsibility_spawnattrs_setdisclaim(&attr, 1);
    pid_t pid;
    int rc = posix_spawnp(&pid, argv[1], NULL, &attr, argv + 1, environ);
    if (rc) { perror("posix_spawnp"); return 127; }
    int status;
    waitpid(pid, &status, 0);
    return WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status);
}
