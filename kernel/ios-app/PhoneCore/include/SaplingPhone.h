// The functions of build/PhoneCore/libsaplingphone.a (../core/main.go). Text is JSON unless noted;
// every returned string must be given to SaplingFree. SaplingCall and SaplingPairNext block.
char *SaplingCall(char *request);
void SaplingDisconnect(void);
void SaplingFree(char *text);
char *SaplingPairStart(char *name); // name: plain text
char *SaplingPairNext(void);
void SaplingPairStop(void);
