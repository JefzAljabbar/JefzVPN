// Wrapper JNI milik JefzVPN di atas libhev-socks5-tunnel.so.
// Memakai nama JNI standar + JNI_OnLoad sendiri, jadi TIDAK bergantung pada
// nama class/method yang didaftarkan hev-jni.c bawaan upstream.
#include <jni.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>

extern int hev_socks5_tunnel_main_from_file (const char *config_path, int tun_fd);
extern void hev_socks5_tunnel_quit (void);

static pthread_t worker;
static int running = 0;
static char *cfg_path = NULL;
static int tun_fd = -1;

static void *
run (void *arg)
{
    (void)arg;
    hev_socks5_tunnel_main_from_file (cfg_path, tun_fd);
    return NULL;
}

// Wajib ada: tanpa ini, dlsym akan menemukan JNI_OnLoad milik hev (dependency) dan gagal.
JNIEXPORT jint JNI_OnLoad (JavaVM *vm, void *reserved)
{
    (void)vm;
    (void)reserved;
    return JNI_VERSION_1_6;
}

JNIEXPORT jint JNICALL
Java_com_jefz_jefzvpn_vpn_NativeTun_start (JNIEnv *env, jclass clazz, jstring path, jint fd)
{
    (void)clazz;
    if (running)
        return -1;
    const char *p = (*env)->GetStringUTFChars (env, path, NULL);
    if (!p)
        return -3;
    cfg_path = strdup (p);
    (*env)->ReleaseStringUTFChars (env, path, p);
    tun_fd = fd;
    if (pthread_create (&worker, NULL, run, NULL) != 0) {
        free (cfg_path);
        cfg_path = NULL;
        return -2;
    }
    running = 1;
    return 0;
}

JNIEXPORT void JNICALL
Java_com_jefz_jefzvpn_vpn_NativeTun_stop (JNIEnv *env, jclass clazz)
{
    (void)env;
    (void)clazz;
    if (!running)
        return;
    hev_socks5_tunnel_quit ();
    pthread_join (worker, NULL);
    free (cfg_path);
    cfg_path = NULL;
    running = 0;
}
