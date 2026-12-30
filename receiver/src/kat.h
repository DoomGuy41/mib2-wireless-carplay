#ifndef KAT_H
#define KAT_H
/* Known-answer self-check run by the daemon at every start. Returns the number
 * of failed checks (0 = all passed). Each result is logged. */
int wcar_kat_run(int full);   /* full: the 3072-bit check too (the self-test at install time) */
#endif
