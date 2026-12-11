#include <spawn.h>
#include <stdio.h>
#include <sys/wait.h>
extern char **environ;
int posix_spawnattr_set_platform_np(posix_spawnattr_t *attr, int platform, unsigned int flags);
int main(int argc, char **argv) {
    if (argc < 2) return 64;
    posix_spawnattr_t attr;
    posix_spawnattr_init(&attr);
    int r = posix_spawnattr_set_platform_np(&attr, 2 /* PLATFORM_IOS */, 0);
    if (r) fprintf(stderr, "set_platform: %d\n", r);
    pid_t pid;
    r = posix_spawn(&pid, argv[1], NULL, &attr, argv + 1, environ);
    if (r) { fprintf(stderr, "posix_spawn: %d\n", r); return 127; }
    int status; waitpid(pid, &status, 0);
    if (WIFSIGNALED(status)) fprintf(stderr, "killed by signal %d\n", WTERMSIG(status));
    return WIFEXITED(status) ? WEXITSTATUS(status) : 128 + WTERMSIG(status);
}
