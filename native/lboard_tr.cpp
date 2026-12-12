// Перевод без интернета для Lboard: модели Firefox Translations (Mozilla, Bergamot) на движке slimt (ответвление DavidVentura/slimt, GPL-2.0).
// Прослойка JNI для dev.lukider.lboard.Offline, плюс проверочная программа (собирается с -DLBOARD_TR_MAIN).
#include "slimt/slimt.hh"

#include <jni.h>

#include <memory>
#include <mutex>
#include <string>
#include <vector>

using namespace slimt;  // NOLINT

namespace {
struct Engine {
  std::shared_ptr<Model> model;
};
std::mutex lock;
std::unique_ptr<Blocking> service;

Blocking &svc() {
  if (!service) {
    Config c;
    c.workers = 1;
    c.cache_size = 0;
    service = std::make_unique<Blocking>(c);
  }
  return *service;
}

Engine *open(const std::string &model, const std::string &vocab, const std::string &tvocab, const std::string &lex, int shape) {
  // shape: слоёв декодера | энкодера << 8 | голов внимания << 16 (Java читает их из настроек в конце файла модели)
  Model::Config mc;
  mc.decoder_layers = shape & 0xFF;
  mc.encoder_layers = (shape >> 8) & 0xFF ? (shape >> 8) & 0xFF : 6;
  mc.feed_forward_depth = 2;
  mc.num_heads = (shape >> 16) & 0xFF ? (shape >> 16) & 0xFF : 8;
  Package<std::string> p{model, vocab, tvocab, lex, ""};
  auto *e = new Engine;
  e->model = std::make_shared<Model>(mc, p);
  return e;
}

std::string translate(Engine *a, Engine *b, const std::string &text) {
  std::lock_guard<std::mutex> g(lock);
  Options o;
  if (b == nullptr) return svc().translate(a->model, {text}, o)[0].target.text;
  return svc().pivot(a->model, b->model, {text}, o)[0].target.text;
}

std::string str(JNIEnv *env, jstring s) {
  const char *c = env->GetStringUTFChars(s, nullptr);
  std::string r(c);
  env->ReleaseStringUTFChars(s, c);
  return r;
}
}  // namespace

extern "C" {
JNIEXPORT jlong JNICALL Java_dev_lukider_lboard_Offline_open(JNIEnv *env, jclass, jstring m, jstring v, jstring tv, jstring l, jint shape) {
  try {
    return reinterpret_cast<jlong>(open(str(env, m), str(env, v), str(env, tv), str(env, l), shape));
  } catch (...) {
    return 0;
  }
}

JNIEXPORT jstring JNICALL Java_dev_lukider_lboard_Offline_translate(JNIEnv *env, jclass, jlong a, jlong b, jstring text) {
  try {
    std::string out = translate(reinterpret_cast<Engine *>(a), reinterpret_cast<Engine *>(b), str(env, text));
    return env->NewStringUTF(out.c_str());
  } catch (...) {
    return nullptr;
  }
}

JNIEXPORT void JNICALL Java_dev_lukider_lboard_Offline_close(JNIEnv *, jclass, jlong a) {
  std::lock_guard<std::mutex> g(lock);
  delete reinterpret_cast<Engine *>(a);
}
}

#ifdef LBOARD_TR_MAIN
#include <chrono>
#include <cstdio>
#include <iostream>
// lboard-tr <папка модели> <пара, напр. ruen> <слоёв декодера> [<папка второй> <пара> <слоёв>]  < текст
int main(int argc, char **argv) {
  auto t0 = std::chrono::steady_clock::now();
  auto mk = [&](int i) {
    std::string d = argv[i], p = argv[i + 1];
    return open(d + "/model." + p + ".intgemm.alphas.bin", d + "/vocab." + p + ".spm", "", d + "/lex.50.50." + p + ".s2t.bin", atoi(argv[i + 2]));
  };
  Engine *a = mk(1), *b = argc > 6 ? mk(4) : nullptr;
  auto t1 = std::chrono::steady_clock::now();
  std::string line;
  while (std::getline(std::cin, line)) {
    auto s = std::chrono::steady_clock::now();
    std::string out = translate(a, b, line);
    auto e = std::chrono::steady_clock::now();
    printf("%s\n  -> %s  (%.0f мс)\n", line.c_str(), out.c_str(), std::chrono::duration<double, std::milli>(e - s).count());
  }
  fprintf(stderr, "загрузка %.0f мс\n", std::chrono::duration<double, std::milli>(t1 - t0).count());
}
#endif
