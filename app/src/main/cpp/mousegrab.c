#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <signal.h>
#include <stdio.h>
#include <string.h>
#include <sys/ioctl.h>
#include <unistd.h>

static volatile sig_atomic_t g_running = 1;

static void handle_signal(int sig) {
    (void)sig;
    g_running = 0;
}

static int is_valid_event_path(const char *path) {
    static const char prefix[] = "/dev/input/event";
    const size_t prefix_len = sizeof(prefix) - 1;
    if (path == NULL || strncmp(path, prefix, prefix_len) != 0) {
        return 0;
    }
    const char *digits = path + prefix_len;
    if (*digits == '\0') {
        return 0;
    }
    for (const char *p = digits; *p != '\0'; ++p) {
        if (*p < '0' || *p > '9') {
            return 0;
        }
    }
    return 1;
}

static const char *ev_key_name(unsigned short code) {
    switch (code) {
        /* Mouse buttons */
        case BTN_LEFT: return "BTN_LEFT";
        case BTN_RIGHT: return "BTN_RIGHT";
        case BTN_MIDDLE: return "BTN_MIDDLE";
        case BTN_SIDE: return "BTN_SIDE";
        case BTN_EXTRA: return "BTN_EXTRA";
        /* Punctuation */
        case KEY_MINUS: return "KEY_MINUS";
        case KEY_EQUAL: return "KEY_EQUAL";
        case KEY_LEFTBRACE: return "KEY_LEFTBRACE";
        case KEY_RIGHTBRACE: return "KEY_RIGHTBRACE";
        case KEY_SEMICOLON: return "KEY_SEMICOLON";
        case KEY_APOSTROPHE: return "KEY_APOSTROPHE";
        case KEY_COMMA: return "KEY_COMMA";
        case KEY_DOT: return "KEY_DOT";
        case KEY_SLASH: return "KEY_SLASH";
        case KEY_BACKSLASH: return "KEY_BACKSLASH";
        /* Letters */
        case KEY_A: return "KEY_A";
        case KEY_B: return "KEY_B";
        case KEY_C: return "KEY_C";
        case KEY_D: return "KEY_D";
        case KEY_E: return "KEY_E";
        case KEY_F: return "KEY_F";
        case KEY_G: return "KEY_G";
        case KEY_H: return "KEY_H";
        case KEY_I: return "KEY_I";
        case KEY_J: return "KEY_J";
        case KEY_K: return "KEY_K";
        case KEY_L: return "KEY_L";
        case KEY_M: return "KEY_M";
        case KEY_N: return "KEY_N";
        case KEY_O: return "KEY_O";
        case KEY_P: return "KEY_P";
        case KEY_Q: return "KEY_Q";
        case KEY_R: return "KEY_R";
        case KEY_S: return "KEY_S";
        case KEY_T: return "KEY_T";
        case KEY_U: return "KEY_U";
        case KEY_V: return "KEY_V";
        case KEY_W: return "KEY_W";
        case KEY_X: return "KEY_X";
        case KEY_Y: return "KEY_Y";
        case KEY_Z: return "KEY_Z";
        /* Numbers */
        case KEY_0: return "KEY_0";
        case KEY_1: return "KEY_1";
        case KEY_2: return "KEY_2";
        case KEY_3: return "KEY_3";
        case KEY_4: return "KEY_4";
        case KEY_5: return "KEY_5";
        case KEY_6: return "KEY_6";
        case KEY_7: return "KEY_7";
        case KEY_8: return "KEY_8";
        case KEY_9: return "KEY_9";
        /* Modifiers & special */
        case KEY_SPACE: return "KEY_SPACE";
        case KEY_ENTER: return "KEY_ENTER";
        case KEY_KPENTER: return "KEY_KPENTER";
        case KEY_ESC: return "KEY_ESC";
        case KEY_TAB: return "KEY_TAB";
        case KEY_BACKSPACE: return "KEY_BACKSPACE";
        case KEY_CAPSLOCK: return "KEY_CAPSLOCK";
        case KEY_GRAVE: return "KEY_GRAVE";
        case KEY_LEFTCTRL: return "KEY_LEFTCTRL";
        case KEY_RIGHTCTRL: return "KEY_RIGHTCTRL";
        case KEY_LEFTALT: return "KEY_LEFTALT";
        case KEY_RIGHTALT: return "KEY_RIGHTALT";
        case KEY_LEFTSHIFT: return "KEY_LEFTSHIFT";
        case KEY_RIGHTSHIFT: return "KEY_RIGHTSHIFT";
        /* Arrows */
        case KEY_UP: return "KEY_UP";
        case KEY_DOWN: return "KEY_DOWN";
        case KEY_LEFT: return "KEY_LEFT";
        case KEY_RIGHT: return "KEY_RIGHT";
        /* Function keys */
        case KEY_F1: return "KEY_F1";
        case KEY_F2: return "KEY_F2";
        case KEY_F3: return "KEY_F3";
        case KEY_F4: return "KEY_F4";
        case KEY_F5: return "KEY_F5";
        case KEY_F6: return "KEY_F6";
        case KEY_F7: return "KEY_F7";
        case KEY_F8: return "KEY_F8";
        case KEY_F9: return "KEY_F9";
        case KEY_F10: return "KEY_F10";
        case KEY_F11: return "KEY_F11";
        case KEY_F12: return "KEY_F12";
        default: return NULL;
    }
}

static const char *ev_rel_name(unsigned short code) {
    switch (code) {
        case REL_X: return "REL_X";
        case REL_Y: return "REL_Y";
        case REL_HWHEEL: return "REL_HWHEEL";
        case REL_WHEEL: return "REL_WHEEL";
#ifdef REL_WHEEL_HI_RES
        case REL_WHEEL_HI_RES: return "REL_WHEEL_HI_RES";
#endif
        default: return NULL;
    }
}

static const char *ev_abs_name(unsigned short code) {
    switch (code) {
        case ABS_X: return "ABS_X";
        case ABS_Y: return "ABS_Y";
        default: return NULL;
    }
}

int main(int argc, char **argv) {
    if (argc < 2 || !is_valid_event_path(argv[1])) {
        printf("open: invalid evdev path\n");
        fflush(stdout);
        return 1;
    }

    const char *path = argv[1];
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) {
        printf("open: %s\n", strerror(errno));
        fflush(stdout);
        return 1;
    }

    if (ioctl(fd, EVIOCGRAB, 1) < 0) {
        printf("grab: %s\n", strerror(errno));
        fflush(stdout);
        close(fd);
        return 2;
    }

    struct sigaction sa;
    memset(&sa, 0, sizeof(sa));
    sa.sa_handler = handle_signal;
    sigemptyset(&sa.sa_mask);
    sigaction(SIGINT, &sa, NULL);
    sigaction(SIGTERM, &sa, NULL);
    sigaction(SIGHUP, &sa, NULL);
    sigaction(SIGPIPE, &sa, NULL);

    printf("GRABBED:%s\n", path);
    fflush(stdout);

    struct input_event events[32];
    while (g_running) {
        ssize_t n = read(fd, events, sizeof(events));
        if (n < 0) {
            if (errno == EINTR) {
                continue;
            }
            printf("open: read failed: %s\n", strerror(errno));
            fflush(stdout);
            break;
        }
        if (n == 0) {
            break;
        }

        size_t count = (size_t)n / sizeof(struct input_event);
        int need_flush = 0;

        for (size_t i = 0; i < count; ++i) {
            const struct input_event *ev = &events[i];
            if (ev->type == EV_REL) {
                const char *name = ev_rel_name(ev->code);
                if (name != NULL) {
                    printf("%s: EV_REL %s %08x\n", path, name, (unsigned int)ev->value);
                    need_flush = 1;
                }
            } else if (ev->type == EV_KEY) {
                const char *name = ev_key_name(ev->code);
                if (name != NULL) {
                    const char *state = (ev->value == 1) ? "DOWN" : (ev->value == 0 ? "UP" : "REPEAT");
                    printf("%s: EV_KEY %s %s\n", path, name, state);
                    fflush(stdout);
                    need_flush = 0;
                }
            } else if (ev->type == EV_ABS) {
                const char *name = ev_abs_name(ev->code);
                if (name != NULL) {
                    printf("%s: EV_ABS %s %08x\n", path, name, (unsigned int)ev->value);
                    need_flush = 1;
                }
            } else if (ev->type == EV_SYN) {
                if (ev->code == SYN_REPORT) {
                    printf("%s: EV_SYN SYN_REPORT 00000000\n", path);
                    fflush(stdout);
                    need_flush = 0;
                } else if (ev->code == SYN_DROPPED) {
                    printf("%s: EV_SYN SYN_DROPPED 00000000\n", path);
                    fflush(stdout);
                    need_flush = 0;
                }
            }
        }

        if (need_flush) {
            fflush(stdout);
        }
    }

    ioctl(fd, EVIOCGRAB, 0);
    close(fd);
    return 0;
}
